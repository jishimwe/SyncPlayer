package com.jpishimwe.syncplayer.ui.navigation

/**
 * A single sheet-drag interaction, carried from the pointer loops to the lone collector in
 * [NavGraph] that drives [com.jpishimwe.syncplayer.ui.player.PlayerSheetState] (GST-02, #49).
 */
internal sealed interface SheetDragEvent {
    /** One drag delta; [deltaY] is positive downward (collapsing direction). */
    data class Delta(
        val deltaY: Float,
    ) : SheetDragEvent

    /** Release; [velocityY] is in px/s, positive downward. */
    data class End(
        val velocityY: Float,
    ) : SheetDragEvent
}
