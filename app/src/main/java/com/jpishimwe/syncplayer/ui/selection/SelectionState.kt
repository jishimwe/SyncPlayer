package com.jpishimwe.syncplayer.ui.selection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What a list has ticked (list-row plan section 7). Select mode *is* a non-empty selection: a
 * long-press ticks one row and so enters it, un-ticking the last row leaves it, and nothing keeps a
 * separate "selecting" flag that could disagree.
 *
 * [K] is the row's identity -- a song id for the library lists, a queue-item id for the queue,
 * where one song can sit twice and a `Set<Long>` would tick both copies (plan section 8).
 *
 * A plain state holder rather than a ViewModel field: a selection is transient and dies with its
 * screen, so it only needs to survive rotation ([rememberSelectionState] saves it).
 */
@Stable
class SelectionState<K : Any>(
    initial: Collection<K> = emptyList(),
) {
    var selected: Set<K> by mutableStateOf(initial.toSet())
        private set

    val isActive: Boolean get() = selected.isNotEmpty()

    val count: Int get() = selected.size

    fun isSelected(key: K): Boolean = key in selected

    fun toggle(key: K) {
        selected = if (key in selected) selected - key else selected + key
    }

    fun select(key: K) {
        selected = selected + key
    }

    fun selectAll(keys: Collection<K>) {
        selected = keys.toSet()
    }

    fun clear() {
        selected = emptySet()
    }

    /** Drops ticks whose row is gone -- a list that changed under the selection. */
    fun retainOnly(keys: Collection<K>) {
        val live = keys.toSet()
        selected = selected.filterTo(mutableSetOf()) { it in live }
    }
}

@Composable
fun <K : Any> rememberSelectionState(): SelectionState<K> =
    rememberSaveable(
        saver =
            Saver(
                save = { state -> state.selected.toList() },
                restore = { saved ->
                    @Suppress("UNCHECKED_CAST")
                    SelectionState(saved as List<K>)
                },
            ),
    ) { SelectionState<K>() }

/**
 * Whether any screen is selecting right now, owned by `NavGraph` and read there to hide the
 * overlay (status line + tab row) and the mini player. Only this flag crosses the boundary -- the
 * selection and its actions stay with the screen that owns the list (plan: implementation sketch).
 */
@Stable
class SelectionModeHost {
    var active: Boolean by mutableStateOf(false)

    /** Set by the screen that is selecting. */
    var onExitRequest: (() -> Unit)? = null

    /** Ends select mode from outside the screen that owns the selection (#165). */
    fun requestExit() {
        onExitRequest?.invoke()
    }
}

val LocalSelectionModeHost = staticCompositionLocalOf { SelectionModeHost() }

/**
 * Reports [selecting] up to the [SelectionModeHost] for as long as this is composed, with [onExit]
 * as the way for the host to end it.
 */
@Composable
fun ReportSelecting(
    selecting: Boolean,
    onExit: () -> Unit,
) {
    val host = LocalSelectionModeHost.current
    val currentOnExit by rememberUpdatedState(onExit)
    DisposableEffect(host, selecting) {
        host.active = selecting
        if (selecting) host.onExitRequest = { currentOnExit() }
        onDispose {
            host.active = false
            host.onExitRequest = null
        }
    }
}
