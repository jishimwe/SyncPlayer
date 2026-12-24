package com.jpishimwe.syncplayer.ui.components

import androidx.annotation.StringRes
import sh.calvin.reorderable.ReorderableCollectionItemScope

// The type declarations SongItem.kt's signature depends on. Split out of that file (issue #37).

sealed interface SongMenuAction {
    // Place it next in queue
    data object PlayNext : SongMenuAction

    // Place it at the end of the queue
    data object AddToQueue : SongMenuAction

    data object AddToPlaylist : SongMenuAction

    data object GoToAlbum : SongMenuAction

    data object GoToArtist : SongMenuAction

    // Open the song's details panel, where its rating lives (#215)
    data object Details : SongMenuAction

    // The list's own removal (Remove from playlist, Remove from queue); the label is the list's.
    data class Remove(
        @StringRes val label: Int,
    ) : SongMenuAction
}

sealed interface SongItemVariant {
    data object Default : SongItemVariant

    /**
     * A drag-handle row inside a `ReorderableColumn`. The variant carries the
     * [ReorderableCollectionItemScope] the handle needs, so a `Reorderable` value cannot exist
     * without one — the previously silent "reorderable but no scope" state is unrepresentable.
     */
    data class Reorderable(
        val scope: ReorderableCollectionItemScope,
    ) : SongItemVariant
}
