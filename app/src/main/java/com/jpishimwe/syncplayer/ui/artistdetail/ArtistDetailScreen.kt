package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.AlbumGridItem
import com.jpishimwe.syncplayer.ui.components.AlbumPlaybackState
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongItemVariant
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.effect.BlurredBackground
import com.jpishimwe.syncplayer.ui.effect.frostedGlassRendered
import com.jpishimwe.syncplayer.ui.effect.rememberContentFadeIn
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.DetailHeroImage
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.theme.MotionTokens

/** Portrait height — roughly square-ish on most phones. */
private val PortraitHeight = 360.dp

/** How much the glass panel overlaps the portrait bottom (the rounded lip). */
private val PanelOverlap = 24.dp

private val PanelCornerRadius = 16.dp
private val PanelTopShape =
    RoundedCornerShape(topStart = PanelCornerRadius, topEnd = PanelCornerRadius)
private val TopBarHeight = 64.dp
private val PanelBorderWidth = 1.dp

// ── Border drawing helpers ────────────────────────────────────────────────────

/**
 * Left + right edges only — used by every content item and the sub-tab row.
 */
private fun DrawScope.drawPanelSides(
    color: Color,
    strokeWidth: Float,
) {
    val path =
        Path().apply {
            moveTo(0f, 0f)
            lineTo(0f, size.height)
            moveTo(size.width, 0f)
            lineTo(size.width, size.height)
        }
    drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round))
}

/**
 * Top arc + left/right edges down to the bottom of this item.
 * Path: bottom-left → up left side → rounded top → down right side → bottom-right.
 * Connects seamlessly with drawPanelSides on the item below.
 */
private fun DrawScope.drawPanelTop(
    color: Color,
    strokeWidth: Float,
    cornerRadius: Float,
) {
    val path =
        Path().apply {
            moveTo(0f, size.height)
            lineTo(0f, cornerRadius)
            arcTo(Rect(0f, 0f, cornerRadius * 2, cornerRadius * 2), 180f, 90f, false)
            lineTo(size.width - cornerRadius, 0f)
            arcTo(
                Rect(size.width - cornerRadius * 2, 0f, size.width, cornerRadius * 2),
                270f,
                90f,
                false,
            )
            lineTo(size.width, size.height)
        }
    drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round))
}

/**
 * Bottom arc + left/right edges up to the top of this item.
 * Path: top-left → down left side → rounded bottom → up right side → top-right.
 * Connects seamlessly with drawPanelSides on the item above.
 */
private fun DrawScope.drawPanelBottom(
    color: Color,
    strokeWidth: Float,
    cornerRadius: Float,
) {
    val path =
        Path().apply {
            moveTo(0f, 0f)
            lineTo(0f, size.height - cornerRadius)
            arcTo(
                Rect(0f, size.height - cornerRadius * 2, cornerRadius * 2, size.height),
                180f,
                -90f,
                false,
            )
            lineTo(size.width - cornerRadius, size.height)
            arcTo(
                Rect(
                    size.width - cornerRadius * 2,
                    size.height - cornerRadius * 2,
                    size.width,
                    size.height,
                ),
                -270f,
                -90f,
                false,
            )
            lineTo(size.width, 0f)
        }
    drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Square))
}

/**
 * Applies the panel border segment appropriate for this item's position.
 * - Top lip:     rounded top corners + left/right edges
 * - Bottom lip:  rounded bottom corners + left/right edges
 * - Everything else: left/right edges only
 *
 * Together all items form one continuous border rectangle that perfectly
 * hugs the scrolling content — no coordinate tracking needed.
 */
private fun Modifier.panelBorder(
    color: Color,
    strokeWidth: Dp = PanelBorderWidth,
    cornerRadius: Dp = PanelCornerRadius,
    isTop: Boolean = false,
    isBottom: Boolean = false,
): Modifier =
    when {
        isTop || isBottom ->
            drawWithContent {
                drawContent()
                val sw = strokeWidth.toPx()
                val cr = cornerRadius.toPx()
                if (isTop) drawPanelTop(color, sw, cr) else drawPanelBottom(color, sw, cr)
            }
        else ->
            drawBehind {
                drawPanelSides(color, strokeWidth.toPx())
            }
    }

// ── Screen ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArtistDetailScreen(
    artistName: String,
    onNavigateBack: () -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onNavigateToAlbumDetail: (Long, String) -> Unit = { _, _ -> },
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: LibraryViewModel = hiltViewModel(LocalActivity.current as ViewModelStoreOwner),
    playerViewModel: PlayerViewModel = hiltViewModel(LocalActivity.current as ViewModelStoreOwner),
) {
    val songs by viewModel.getSongsByArtist(artistName).collectAsStateWithLifecycle(emptyList())
    val albums by viewModel.getAlbumsByArtist(artistName).collectAsStateWithLifecycle(emptyList())
    val artist by viewModel.getArtistByName(artistName).collectAsStateWithLifecycle(null)
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentSongId = playerUiState.currentSong?.id
    val currentAlbumId = playerUiState.currentSong?.albumId

    ArtistDetailScreenContent(
        artist = artist,
        artistName = artistName,
        songs = songs,
        albums = albums,
        currentSongId = currentSongId,
        currentAlbumId = currentAlbumId,
        onSongClick = { songsToPlay, index ->
            playerViewModel.onEvent(PlayerEvent.PlaySongs(songsToPlay, index))
            onNavigateToNowPlaying()
        },
        onAlbumClick = onNavigateToAlbumDetail,
        onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNext(it)) },
        onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddToQueue(it)) },
        onAddToPlaylist = onAddToPlaylist,
        onNavigateBack = onNavigateBack,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArtistDetailScreenContent(
    artist: Artist?,
    artistName: String,
    songs: List<Song>,
    albums: List<Album>,
    currentSongId: Long?,
    currentAlbumId: Long?,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onAlbumClick: (Long, String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onNavigateBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    var selectedSubTab by remember { mutableStateOf(ArtistSubTab.Songs) }
    val lazyListState = rememberLazyListState()

    val parallaxOffset by remember {
        derivedStateOf {
            val firstItem = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull()
            if (firstItem != null) (-firstItem.offset.toFloat()).coerceAtLeast(0f) else 0f
        }
    }

    val contentAlpha = rememberContentFadeIn()
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)

    // ── Root ──────────────────────────────────────────────────────────────────
    Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        // Layer 0 — blurred background
        Box(modifier = Modifier.alpha(contentAlpha.value)) { BlurredBackground() }

        // Layer 1 — hero image with parallax
        DetailHeroImage(
            imageModel = artist?.artUri,
            contentDescription = artistName,
            heroHeight = PortraitHeight,
            parallaxOffset = parallaxOffset,
            sharedElementModifier =
                if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                    { mod ->
                        with(sharedTransitionScope) {
                            mod.sharedElement(
                                rememberSharedContentState(key = "artist_art_$artistName"),
                                animatedVisibilityScope = animatedVisibilityScope,
                                boundsTransform = { _, _ -> MotionTokens.SharedElementBoundsSpec },
                            )
                        }
                    }
                } else {
                    null
                },
        )

        // Layer 2 — scrollable panel
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(top = TopBarHeight)
                    .alpha(contentAlpha.value),
        ) {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        top = PortraitHeight - PanelOverlap - TopBarHeight,
                        start = 8.dp,
                        end = 8.dp,
                        bottom = MiniPlayerPeek + 16.dp,
                    ),
            ) {
                // Top lip — draws rounded top + left/right edges down to its bottom
                stickyHeader(key = "panel_lip") {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(PanelOverlap)
                                .panelBorder(borderColor, isTop = true)
                                .clip(PanelTopShape)
                                .frostedGlassRendered(),
                    )

                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                                ).panelBorder(borderColor)
                                .padding(8.dp),
                    ) {
                        ArtistSubTabHeader(
                            selectedSubTab = selectedSubTab,
                            onSubTabChanged = { selectedSubTab = it },
                            songs = songs,
                            onSongClick = onSongClick,
                        )
                    }
                }

                // Sub-tab row — left/right edges only
//                stickyHeader(key = "subtabs") {
//                    Box(
//                        modifier =
//                            Modifier
//                                .fillMaxWidth()
//                                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.75f))
//                                .panelBorder(borderColor)
//                                .padding(8.dp),
//                    ) {
//                        ArtistSubTabHeader(
//                            selectedSubTab = selectedSubTab,
//                            onSubTabChanged = { selectedSubTab = it },
//                            songs = songs,
//                            onSongClick = onSongClick,
//                        )
//                    }
//                }

                // Song items — left/right edges only
                when (selectedSubTab) {
                    ArtistSubTab.Songs -> {
                        itemsIndexed(songs, key = { _, s -> "song_${s.id}" }) { index, song ->
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .background(
                                            MaterialTheme.colorScheme.background.copy(
                                                alpha = 0.75f,
                                            ),
                                        ).panelBorder(borderColor),
                            ) {
                                SongItem(
                                    song = song,
                                    onClick = { onSongClick(songs, index) },
                                    isPlaying = song.id == currentSongId,
                                    variant = SongItemVariant.Default,
                                    menuActions =
                                        listOf(
                                            SongMenuAction.PlayNext,
                                            SongMenuAction.AddToQueue,
                                            SongMenuAction.AddToPlaylist,
                                            SongMenuAction.GoToAlbum,
                                        ),
                                    onMenuAction = { action ->
                                        when (action) {
                                            SongMenuAction.PlayNext -> {
                                                onPlayNext(song)
                                            }

                                            SongMenuAction.AddToQueue -> {
                                                onAddToQueue(song)
                                            }

                                            SongMenuAction.GoToAlbum -> {
                                                onAlbumClick(song.albumId, song.album)
                                            }

                                            SongMenuAction.AddToPlaylist -> {
                                                onAddToPlaylist(listOf(song.id))
                                            }

                                            else -> {}
                                        }
                                    },
                                )
                            }
                        }
                    }

                    ArtistSubTab.Albums -> {
                        val albumRows = albums.chunked(2)
                        items(albumRows.size, key = { "album_row_$it" }) { rowIndex ->
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.background)
                                        .panelBorder(borderColor)
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                albumRows[rowIndex].forEach { album ->
                                    AlbumGridItem(
                                        album = album,
                                        playbackState =
                                            if (album.id == currentAlbumId) {
                                                AlbumPlaybackState.Playing
                                            } else {
                                                AlbumPlaybackState.Default
                                            },
                                        onClick = { onAlbumClick(album.id, album.name) },
                                        onPlayClick = { onAlbumClick(album.id, album.name) },
                                        onPlayAll = { onAlbumClick(album.id, album.name) },
                                        onAddToQueue = {
                                            songs
                                                .filter { it.albumId == album.id }
                                                .sortedBy { it.trackNumber }
                                                .forEach { onAddToQueue(it) }
                                        },
                                        onAddToPlaylist = {
                                            onAddToPlaylist(
                                                songs
                                                    .filter {
                                                        it.albumId == album.id
                                                    }.map { it.id },
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (albumRows[rowIndex].size < 2) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Bottom lip — draws rounded bottom + left/right edges up to its top
                item(key = "panel_lip_bottom") {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(PanelOverlap)
                                .panelBorder(borderColor, isBottom = true)
                                .clip(
                                    RoundedCornerShape(
                                        bottomStart = PanelCornerRadius,
                                        bottomEnd = PanelCornerRadius,
                                    ),
                                ).frostedGlassRendered(),
                    )
                }
            }
        }

        // Layer 3 — top bar
        Box(modifier = Modifier.align(Alignment.TopStart).clip(RoundedCornerShape(16.dp))) {
            ArtistDetailTopBar(
                artistName = artistName,
                albumCount = albums.size,
                songCount = songs.size,
                onNavigateBack = onNavigateBack,
                onAddAllToPlaylist = { onAddToPlaylist(songs.map { it.id }) },
                contentAlpha = contentAlpha.value,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
            )
        }
    }
}
