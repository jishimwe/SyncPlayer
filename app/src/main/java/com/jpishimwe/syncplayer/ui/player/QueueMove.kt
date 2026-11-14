package com.jpishimwe.syncplayer.ui.player

/** One `reorderQueue` call: move [queueItemId] so it ends at [toPosition] in the queue. */
data class QueueMove(
    val queueItemId: String,
    val toPosition: Int,
)

/**
 * The reorders that move [selectedIds] to follow the current track as one block, in queue order
 * (list-row plan section 8). The current track stays where it is relative to the rest; a selected
 * item from the played history is brought forward past it, a selected up-next item is pulled up
 * behind it.
 *
 * Each move's position is the item's final index in the queue *after the moves before it* --
 * `moveMediaItem`'s own meaning -- so the plan simulates the list as it goes instead of reading
 * the live queue back between moves, which would race the controller's own re-sync. A selected
 * item already in its place yields no move.
 *
 * The current track itself is never moved, even when it is selected ("Play next leaves the current
 * track where it is and moves the rest of the selection after it").
 */
fun planMoveAfterCurrent(
    queueIds: List<String>,
    currentIndex: Int,
    selectedIds: Set<String>,
): List<QueueMove> {
    val currentId = queueIds.getOrNull(currentIndex) ?: return emptyList()
    val toMove = queueIds.filter { it in selectedIds && it != currentId }
    val simulated = queueIds.toMutableList()
    val moves = mutableListOf<QueueMove>()
    toMove.forEachIndexed { placed, id ->
        val from = simulated.indexOf(id)
        simulated.removeAt(from)
        val destination = simulated.indexOf(currentId) + 1 + placed
        simulated.add(destination, id)
        if (destination != from) moves += QueueMove(id, destination)
    }
    return moves
}
