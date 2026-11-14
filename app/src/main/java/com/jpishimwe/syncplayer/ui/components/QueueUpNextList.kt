package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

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
