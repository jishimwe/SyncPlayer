package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.albumKey
import com.jpishimwe.syncplayer.model.key
import com.jpishimwe.syncplayer.model.stableId
import com.jpishimwe.syncplayer.ui.components.RowFigure
import com.jpishimwe.syncplayer.ui.components.SongMenu
import com.jpishimwe.syncplayer.ui.components.SongMenuOverflow
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

/**
 * The Albums/Songs facet list. `currentSongId`/`isPlayerVisible` are null/false exactly when
 * `playerUiState.currentSong` is (ArtistDetailScreen), the same condition NavGraph.kt gates the
 * mini player's presence on. Split out of ArtistDetailSections.kt (issue #37) -- it was the
 * single largest piece there.
 */
@Composable
internal fun ArtistCatalogList(
    selectedFacet: ArtistSubTab,
    albums: List<Album>,
    songs: List<Song>,
    currentAlbumKey: AlbumKey?,
    currentSongId: Long?,
    onAlbumClick: (AlbumKey) -> Unit,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onShowDetails: (songId: Long) -> Unit,
    lazyListState: LazyListState,
    isPlayerVisible: Boolean,
    modifier: Modifier = Modifier,
    selection: SelectionState<Long>? = null,
) {
    // No go-to-artist: this is the artist.
    val songMenu =
        SongMenu(
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onGoToAlbum = onAlbumClick,
        )
    // Year is the albums' figure, but only while some album has one: a list whose rows switch
    // between figures reads as broken, so with no year anywhere it is duration for all (plan 2).
    val albumYears =
        albums.associate { album ->
            album.key to
                songs.filter { it.albumKey == album.key }.maxOfOrNull { it.year }
        }
    val showYears = albumYears.values.any { (it ?: 0) > 0 }
    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        contentPadding =
            PaddingValues(
                bottom =
                    rememberMiniPlayerInset(
                        isPlayerVisible = isPlayerVisible,
                        isSelecting = selection?.isActive == true,
                    ),
            ),
    ) {
        when (selectedFacet) {
            ArtistSubTab.Albums -> {
                itemsIndexed(albums, key = { _, a -> "album_" + a.key.stableId }) { _, album ->
                    val albumSongs = songs.filter { it.albumKey == album.key }
                    ArtistCatalogRow(
                        imageUri = album.albumArtUri,
                        imageContentDescription =
                            stringResource(R.string.cd_album_art, album.name),
                        title = album.name,
                        subtitle =
                            pluralStringResource(
                                R.plurals.song_count_label,
                                album.songCount,
                                album.songCount,
                            ),
                        figure =
                            if (showYears) {
                                RowFigure.Year(albumYears[album.key] ?: 0)
                            } else {
                                RowFigure.Duration(albumSongs.sumOf { it.duration })
                            },
                        // The standing decision lists where the semantic accent may
                        // appear, and an album row is not on that list -- but the
                        // artboard marks the album containing the current song this way,
                        // so this spike builds it as drawn and the report says whether
                        // the standing decision should grow a fourth place or this should
                        // come back out.
                        isPlaying = album.key == currentAlbumKey,
                        onClick = { onAlbumClick(album.key) },
                        trailing = {
                            ArtistAlbumRowMenu(
                                albumName = album.name,
                                onAddToQueue = {
                                    albumSongs
                                        .sortedBy { it.trackNumber }
                                        .forEach(onAddToQueue)
                                },
                                onAddToPlaylist = {
                                    onAddToPlaylist(albumSongs.map { it.id })
                                },
                            )
                        },
                    )
                }
            }

            ArtistSubTab.Songs -> {
                itemsIndexed(songs, key = { _, s -> "song_" + s.id }) { index, song ->
                    val selecting = selection?.isActive == true
                    ArtistCatalogRow(
                        imageUri = song.albumArtUri,
                        imageContentDescription =
                            stringResource(R.string.cd_album_art, song.album),
                        title = song.title,
                        subtitle = song.album,
                        figure = RowFigure.Duration(song.duration),
                        isPlaying = song.id == currentSongId,
                        onClick = {
                            if (selecting) selection.toggle(song.id) else onSongClick(songs, index)
                        },
                        selectMode = selecting,
                        checked = selection?.isSelected(song.id) == true,
                        onLongClick = selection?.let { { it.select(song.id) } },
                        trailing = {
                            SongMenuOverflow(song = song, menu = songMenu)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Per-album queue/playlist actions -- the Albums facet's own row menu, since a whole album's
 * songs are the unit of action here, not one song. Not drawn on the artboard's row template (no
 * artboard row shows a trailing menu glyph at all); added for functional parity with what the
 * pre-restyle screen's `AlbumGridItem` menu already did, the same undrawn-but-sensible addition
 * `AlbumTrackRow`'s own trailing `SongMenuOverflow` makes on Album detail.
 */
@Composable
private fun ArtistAlbumRowMenu(
    albumName: String,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Icon(
            imageVector = Icons.Default.MoreVert,
            contentDescription = stringResource(R.string.cd_album_options, albumName),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .size(TouchTarget)
                    .clickable { expanded = true }
                    .padding(Spacing.md),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.album_menu_add_to_queue)) },
                onClick = {
                    expanded = false
                    onAddToQueue()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.album_menu_add_to_playlist)) },
                onClick = {
                    expanded = false
                    onAddToPlaylist()
                },
            )
        }
    }
}
