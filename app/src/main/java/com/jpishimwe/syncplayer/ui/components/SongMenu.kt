package com.jpishimwe.syncplayer.ui.components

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
 * [actions] keeps the one order every screen already used: play next, play now, add to queue,
 * add to playlist, go to artist, go to album.
 */
class SongMenu(
    private val onPlayNext: ((Song) -> Unit)? = null,
    private val onPlayNow: ((Song) -> Unit)? = null,
    private val onAddToQueue: ((Song) -> Unit)? = null,
    private val onAddToPlaylist: ((songIds: List<Long>) -> Unit)? = null,
    private val onGoToArtist: ((artistName: String) -> Unit)? = null,
    private val onGoToAlbum: ((AlbumKey) -> Unit)? = null,
) {
    val actions: List<SongMenuAction> =
        buildList {
            if (onPlayNext != null) add(SongMenuAction.PlayNext)
            if (onPlayNow != null) add(SongMenuAction.PlayNow)
            if (onAddToQueue != null) add(SongMenuAction.AddToQueue)
            if (onAddToPlaylist != null) add(SongMenuAction.AddToPlaylist)
            if (onGoToArtist != null) add(SongMenuAction.GoToArtist)
            if (onGoToAlbum != null) add(SongMenuAction.GoToAlbum)
        }

    fun dispatch(
        song: Song,
        action: SongMenuAction,
    ) {
        when (action) {
            SongMenuAction.PlayNext -> onPlayNext?.invoke(song)
            SongMenuAction.PlayNow -> onPlayNow?.invoke(song)
            SongMenuAction.AddToQueue -> onAddToQueue?.invoke(song)
            SongMenuAction.AddToPlaylist -> onAddToPlaylist?.invoke(listOf(song.id))
            SongMenuAction.GoToArtist -> onGoToArtist?.invoke(song.artist)
            SongMenuAction.GoToAlbum -> onGoToAlbum?.invoke(song.albumKey)
        }
    }
}
