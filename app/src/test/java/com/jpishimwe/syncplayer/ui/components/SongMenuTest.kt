package com.jpishimwe.syncplayer.ui.components

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SongMenuTest {
    private val song =
        Song(
            id = 7L,
            title = "Title",
            artist = "Artist",
            albumArtist = "Album Artist",
            album = "Album",
            albumId = 42L,
            duration = 1_000L,
            trackNumber = 1,
            year = 2020,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )

    @Test
    fun `actions list only the callbacks supplied, in the fixed order`() {
        val menu =
            SongMenu(
                onGoToAlbum = {},
                onAddToQueue = {},
                onPlayNext = {},
            )

        assertEquals(
            listOf(SongMenuAction.PlayNext, SongMenuAction.AddToQueue, SongMenuAction.GoToAlbum),
            menu.actions,
        )
    }

    @Test
    fun `a menu with no callbacks offers nothing`() {
        assertEquals(emptyList<SongMenuAction>(), SongMenu().actions)
    }

    @Test
    fun `dispatch routes each action to its callback with the song's own fields`() {
        val calls = mutableListOf<String>()
        val menu =
            SongMenu(
                onPlayNext = { calls += "next:${it.id}" },
                onPlayNow = { calls += "now:${it.id}" },
                onAddToQueue = { calls += "queue:${it.id}" },
                onAddToPlaylist = { calls += "playlist:$it" },
                onGoToArtist = { calls += "artist:$it" },
                onGoToAlbum = { calls += "album:${it.album}/${it.albumArtist}" },
            )

        menu.actions.forEach { menu.dispatch(song, it) }

        assertEquals(
            listOf(
                "next:7",
                "now:7",
                "queue:7",
                "playlist:[7]",
                "artist:Artist",
                "album:Album/Album Artist",
            ),
            calls,
        )
    }

    @Test
    fun `dispatching an action the menu does not offer is a no-op`() {
        val calls = mutableListOf<String>()
        val menu = SongMenu(onPlayNext = { calls += "next" })

        menu.dispatch(song, SongMenuAction.GoToAlbum)

        assertEquals(emptyList<String>(), calls)
    }
}
