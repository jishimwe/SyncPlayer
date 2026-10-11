package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.NowPlayingSkin
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.theme.MetaLabelSmall
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.util.formatDuration
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** Rows older than the current track, collapsed to a count until tapped open. */
@Composable
internal fun QueueHistorySection(
    history: List<QueueItem>,
    expanded: Boolean,
    skin: NowPlayingSkin,
    onToggle: () -> Unit,
    onSongClick: (index: Int) -> Unit,
    selection: SelectionState<String>? = null,
) {
    val toggleDescription =
        if (expanded) {
            stringResource(R.string.cd_collapse_history)
        } else {
            stringResource(R.string.cd_expand_history)
        }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector =
                if (expanded) {
                    Icons.Default.KeyboardArrowDown
                } else {
                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                },
            contentDescription = toggleDescription,
            tint = skin.dim,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = pluralStringResource(R.plurals.queue_history_count, history.size, history.size),
            style = MetaLabelSmall,
            color = skin.dim,
        )
    }

    if (expanded) {
        QueueHistoryList(
            history = history,
            skin = skin,
            onSongClick = onSongClick,
            selection = selection,
        )
    }
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(skin.seamTrack))
}

/**
 * The expanded history rows sit in a bounded [verticalScroll], not a second [LazyColumn]: the
 * up-next list below is the sheet's real scroll region and two lazy lists in one Column fight.
 */
@Composable
private fun QueueHistoryList(
    history: List<QueueItem>,
    skin: NowPlayingSkin,
    onSongClick: (index: Int) -> Unit,
    selection: SelectionState<String>?,
) {
    val shown = MAX_HISTORY_ROWS.coerceAtMost(history.size)
    val firstShown = history.size - shown
    val earlier = firstShown

    Column(
        modifier =
            Modifier
                .heightIn(max = 232.dp)
                .verticalScroll(rememberScrollState()),
    ) {
        if (earlier > 0) {
            Text(
                text = stringResource(R.string.queue_history_more, earlier),
                style = MetaLabelSmall,
                color = skin.dim,
                modifier = Modifier.padding(start = 56.dp, bottom = Spacing.sm),
            )
        }
        history.subList(firstShown, history.size).forEachIndexed { offset, item ->
            val selecting = selection?.isActive == true
            QueueHistoryRow(
                song = item.song,
                skin = skin,
                onClick = {
                    if (selecting) selection.toggle(item.id) else onSongClick(firstShown + offset)
                },
                selectMode = selecting,
                checked = selection?.isSelected(item.id) == true,
                onLongClick = selection?.let { { it.select(item.id) } },
            )
        }
    }
}

@Composable
private fun QueueHistoryRow(
    song: Song,
    skin: NowPlayingSkin,
    onClick: () -> Unit,
    selectMode: Boolean,
    checked: Boolean,
    onLongClick: (() -> Unit)?,
) {
    // A compact row: 46dp, 28dp art, no vertical padding -- under the 48dp target the other rows
    // keep, which is left for the queue's own refinement pass.
    ListRow(
        onClick = onClick,
        onLongClick = if (selectMode) null else onLongClick,
        background = if (selectMode && checked) selectedRowGround() else Color.Unspecified,
        height = 46.dp,
        leading = {
            AsyncImage(
                model = song.albumArtUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                error = rememberVectorPainter(Icons.AutoMirrored.Filled.QueueMusic),
                modifier = Modifier.size(28.dp),
            )
        },
    ) {
        Text(
            text = song.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Light),
            color = skin.dim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(ListRowDefaults.TrailingGap))
        Text(
            text = formatDuration(song.duration),
            style = MonoTabularNumerals,
            color = skin.dim,
        )
        if (selectMode) SelectionCheckbox(checked = checked)
    }
}

/** The current song's playhead -- a 3dp swatch rule, non-interactive, mirroring 2A's seam. */
@Composable
internal fun NowPlayingSeekRule(
    fraction: Float,
    skin: NowPlayingSkin,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .drawBehind {
                    drawRect(skin.seamTrack)
                    drawRect(skin.seamProgress, size = Size(size.width * clamped, size.height))
                },
    )
}

/** The reorderable UP NEXT list. Its lazy indices are local; callers offset them back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QueueUpNextList(
    upNext: List<QueueItem>,
    firstUpNext: Int,
    onSongClick: (index: Int) -> Unit,
    onRemove: (String) -> Unit,
    onReorder: (String, Int) -> Unit,
    modifier: Modifier = Modifier,
    selection: SelectionState<String>? = null,
    // Built per row: two queue rows can hold the same song, so the menu captures the queue-item
    // id rather than the song (plan section 6).
    menuFor: (QueueItem) -> SongMenu? = { null },
    bottomPadding: Dp = 0.dp,
) {
    val lazyListState = rememberLazyListState()
    val reorderableState =
        rememberReorderableLazyListState(lazyListState) { from, to ->
            onReorder(from.key.toString(), to.index + firstUpNext)
        }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        contentPadding = PaddingValues(bottom = bottomPadding),
    ) {
        itemsIndexed(
            items = upNext,
            key = { _, item -> item.id },
        ) { index, item ->
            ReorderableItem(reorderableState, key = item.id) { isDragging ->
                val selecting = selection?.isActive == true
                val dismissState =
                    rememberSwipeToDismissBoxState(
                        // confirmValueChange is a state-validation hook: it only vets whether the
                        // dismiss is allowed. The removal side effect runs from the settle
                        // LaunchedEffect below, once the dismiss animation has landed (IX-04).
                        confirmValueChange = { value ->
                            value == SwipeToDismissBoxValue.EndToStart
                        },
                        positionalThreshold = { with(density) { 80.dp.toPx() } },
                    )

                LaunchedEffect(dismissState.currentValue) {
                    if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRemove(item.id)
                    }
                }

                val isSwiping = dismissState.targetValue != SwipeToDismissBoxValue.Settled
                val errorColor = MaterialTheme.colorScheme.error
                val bgColor by animateColorAsState(
                    targetValue = if (isSwiping) errorColor else Color.Transparent,
                    label = "swipe-bg",
                )

                SwipeToDismissBox(
                    state = dismissState,
                    enableDismissFromStartToEnd = false,
                    // Swipe, like drag, is off while selecting (plan section 7).
                    enableDismissFromEndToStart = !selecting,
                    backgroundContent = {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(bgColor)
                                    .padding(end = 24.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            if (isSwiping) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onError,
                                )
                            }
                        }
                    },
                ) {
                    SongItem(
                        song = item.song,
                        onClick = {
                            if (selecting) {
                                selection.toggle(item.id)
                            } else {
                                onSongClick(
                                    firstUpNext + index,
                                )
                            }
                        },
                        isPlaying = false,
                        isSelected = isSwiping,
                        isDragging = isDragging,
                        variant = SongItemVariant.Reorderable(this@ReorderableItem),
                        menu = menuFor(item),
                        selectMode = selecting,
                        checked = selection?.isSelected(item.id) == true,
                        onLongClick = selection?.let { { it.select(item.id) } },
                    )
                }
            }
        }
    }
}

/** Shown in place of the up-next list whenever nothing is queued ahead. */
@Composable
internal fun NothingQueued(
    skin: NowPlayingSkin,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
            contentDescription = null,
            tint = skin.dim,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = stringResource(R.string.queue_nothing_queued),
            style = MetaLabelSmall,
            color = skin.muted,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = stringResource(R.string.queue_nothing_queued_hint),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Light),
            color = skin.dim,
        )
    }
}

private const val MAX_HISTORY_ROWS = 20
