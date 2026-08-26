package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.components.SongMenuOverflow
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Spacing

/** The scrim disc the two controls sit on, so nothing is ever written directly on the artwork. */
private val ControlScrim = Color.Black.copy(alpha = 0.45f)
private val ControlSize: Dp = 40.dp
private val StripHeight: Dp = 48.dp

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AlbumDetailScreen(
    albumId: Long,
    albumName: String,
    onNavigateBack: () -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onNavigateToArtistDetail: (String) -> Unit = {},
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: LibraryViewModel = hiltViewModel(LocalActivity.current as ViewModelStoreOwner),
    playerViewModel: PlayerViewModel = hiltViewModel(LocalActivity.current as ViewModelStoreOwner),
) {
    val songs by viewModel.getSongsByAlbum(albumId).collectAsStateWithLifecycle(emptyList())
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentSongId = playerUiState.currentSong?.id

    AlbumDetailScreenContent(
        albumId = albumId,
        albumName = albumName,
        songs = songs,
        currentSongId = currentSongId,
        onSongClick = { songsToPlay, index ->
            playerViewModel.onEvent(PlayerEvent.PlaySongs(songsToPlay, index))
            onNavigateToNowPlaying()
        },
        onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNext(it)) },
        onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddToQueue(it)) },
        onAddToPlaylist = onAddToPlaylist,
        onNavigateToArtist = onNavigateToArtistDetail,
        onNavigateBack = onNavigateBack,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
    )
}

/**
 * Direction C -- artwork first.
 *
 * The cover is full width, square and sharp, and NOTHING is written on it: the two controls sit
 * on their own scrim discs. Below it is a hard edge onto solid ground, and every piece of type
 * lives there. That is the whole idea -- the pre-spike screen was unreadable in places not
 * because the picture was big but because text sat on top of it.
 *
 * What this deletes: the glass panel that slid over the art, its two rounded lips, the blurred
 * backdrop of the previous screen, the pill top bar, the accent-bordered action bar, and the
 * parallax with its content-padding arithmetic. The art is simply the first item of the list
 * now, so it scrolls with the page.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AlbumDetailScreenContent(
    albumName: String,
    songs: List<Song>,
    currentSongId: Long?,
    // Accepts a list so shuffle can pass songs.shuffled()
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onNavigateToArtist: (String) -> Unit,
    onNavigateBack: () -> Unit,
    albumId: Long = 0L,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val albumArtUri = songs.firstOrNull { it.albumArtUri != null }?.albumArtUri
    val artist = songs.firstOrNull()?.artist.orEmpty()
    val year = songs.firstOrNull()?.year ?: 0
    val lazyListState = rememberLazyListState()
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            state = lazyListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = MiniPlayerPeek),
        ) {
            item(key = "cover") {
                AlbumCover(
                    albumArtUri = albumArtUri,
                    albumName = albumName,
                    albumId = albumId,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }

            item(key = "title") {
                AlbumTitleBlock(albumName = albumName, artist = artist, year = year)
            }

            item(key = "strip") {
                AlbumStrip(
                    albumName = albumName,
                    songs = songs,
                    onShuffle = { onSongClick(songs.shuffled(), 0) },
                    onPlay = { onSongClick(songs, 0) },
                )
            }

            itemsIndexed(songs, key = { _, s -> "song_${s.id}" }) { index, song ->
                AlbumTrackRow(
                    song = song,
                    isPlaying = song.id == currentSongId,
                    onClick = { onSongClick(songs, index) },
                    trailing = {
                        SongMenuOverflow(
                            actions =
                                listOf(
                                    SongMenuAction.PlayNext,
                                    SongMenuAction.AddToQueue,
                                    SongMenuAction.AddToPlaylist,
                                    SongMenuAction.GoToArtist,
                                ),
                            onAction = { action ->
                                when (action) {
                                    SongMenuAction.PlayNext -> onPlayNext(song)
                                    SongMenuAction.AddToQueue -> onAddToQueue(song)
                                    SongMenuAction.GoToArtist -> onNavigateToArtist(song.artist)
                                    SongMenuAction.AddToPlaylist -> onAddToPlaylist(listOf(song.id))
                                    else -> {}
                                }
                            },
                        )
                    },
                )
            }
        }

        // Pinned so they survive the cover scrolling away. Whether a floating disc over a plain
        // list reads well is exactly the sort of thing the spike exists to answer.
        Row(
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScrimControl(onClick = onNavigateBack) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White,
                    modifier = Modifier.size(IconSize.sm),
                )
            }
            Spacer(Modifier.weight(1f))
            Box {
                ScrimControl(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.cd_album_options, albumName),
                        tint = Color.White,
                        modifier = Modifier.size(IconSize.sm),
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_add_all_to_playlist)) },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist(songs.map { it.id })
                        },
                    )
                }
            }
        }
    }
}

/** Full width, square, sharp. Nothing is drawn on it. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AlbumCover(
    albumArtUri: String?,
    albumName: String,
    albumId: Long,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val shared =
        if (sharedTransitionScope != null && animatedVisibilityScope != null && albumId != 0L) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = "album_art_$albumId"),
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }
        } else {
            Modifier
        }

    SubcomposeAsyncImage(
        model = albumArtUri,
        contentDescription = stringResource(R.string.cd_album_art, albumName),
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().aspectRatio(1f).then(shared),
        error = {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Album,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(IconSize.xl),
                )
            }
        },
    )
}

/** Type on solid ground, on the 16dp spine. */
@Composable
private fun AlbumTitleBlock(
    albumName: String,
    artist: String,
    year: Int,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg),
    ) {
        Text(
            text = albumName,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraLight,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = if (year > 0) artist + " · " + year else artist,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Flat, square, borderless -- the library strip idiom rather than a glass bar. */
@Composable
private fun AlbumStrip(
    albumName: String,
    songs: List<Song>,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
) {
    val totalMinutes = (songs.sumOf { it.duration } / 60_000L).toInt()
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(StripHeight)
                .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text =
                pluralStringResource(
                    R.plurals.album_track_summary,
                    songs.size,
                    songs.size,
                    totalMinutes,
                ),
            style = MonoTabularNumerals,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onShuffle) {
            Icon(
                imageVector = Icons.Default.Shuffle,
                contentDescription = stringResource(R.string.cd_library_shuffle),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(IconSize.sm),
            )
        }
        IconButton(onClick = onPlay) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = stringResource(R.string.cd_play_album, albumName),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(IconSize.sm),
            )
        }
    }
}

/** A control on the artwork always gets its own scrim, never a bare glyph. */
@Composable
private fun ScrimControl(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.size(ControlSize).background(ControlScrim, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(ControlSize)) { content() }
    }
}
