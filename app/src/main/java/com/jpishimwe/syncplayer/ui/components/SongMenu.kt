package com.jpishimwe.syncplayer.ui.components

import androidx.annotation.StringRes
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.albumKey

/**
 * A song row's overflow menu, described by the callbacks a screen can honour.
 *
 * An action is offered exactly when its callback is non-null, so the menu a row shows and what the
 * row does with a tap cannot drift apart. Six screens used to write both halves by hand -- a
 * `listOf(...)` and a `when` with an `else -> {}` for the actions they never listed.
 *
 * [actions] is one order on every screen: play next, add to queue, add to playlist, go to album,
 * go to artist, details, then the list's own removal (list-row plan section 6). "Play now" is gone -- the
 * row tap does it.
 */
class SongMenu(
    private val onPlayNext: ((Song) -> Unit)? = null,
    private val onAddToQueue: ((Song) -> Unit)? = null,
    private val onAddToPlaylist: ((songIds: List<Long>) -> Unit)? = null,
    private val onGoToArtist: ((artistName: String) -> Unit)? = null,
    private val onGoToAlbum: ((AlbumKey) -> Unit)? = null,
    private val onShowDetails: ((songId: Long) -> Unit)? = null,
    private val onRemove: ((Song) -> Unit)? = null,
    @StringRes private val removeLabel: Int = R.string.menu_remove_from_playlist,
) {
    val actions: List<SongMenuAction> =
        buildList {
            if (onPlayNext != null) add(SongMenuAction.PlayNext)
            if (onAddToQueue != null) add(SongMenuAction.AddToQueue)
            if (onAddToPlaylist != null) add(SongMenuAction.AddToPlaylist)
            if (onGoToAlbum != null) add(SongMenuAction.GoToAlbum)
            if (onGoToArtist != null) add(SongMenuAction.GoToArtist)
            if (onShowDetails != null) add(SongMenuAction.Details)
            if (onRemove != null) add(SongMenuAction.Remove(removeLabel))
        }

    fun dispatch(
        song: Song,
        action: SongMenuAction,
    ) {
        when (action) {
            SongMenuAction.PlayNext -> onPlayNext?.invoke(song)
            SongMenuAction.AddToQueue -> onAddToQueue?.invoke(song)
            SongMenuAction.AddToPlaylist -> onAddToPlaylist?.invoke(listOf(song.id))
            SongMenuAction.GoToAlbum -> onGoToAlbum?.invoke(song.albumKey)
            SongMenuAction.GoToArtist -> onGoToArtist?.invoke(song.artist)
            SongMenuAction.Details -> onShowDetails?.invoke(song.id)
            is SongMenuAction.Remove -> onRemove?.invoke(song)
        }
    }
}
