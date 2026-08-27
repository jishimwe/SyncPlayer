package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.jpishimwe.syncplayer.ui.shared.panelBelowSeam
import com.jpishimwe.syncplayer.ui.shared.rememberDetailSeamState
import com.jpishimwe.syncplayer.ui.shared.seamHeight
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import java.util.Locale
import kotlin.math.roundToInt

// -- Proportions -------------------------------------------------------------
//
// Seam positions are fractions of viewport height, not fixed dp: the drawing is 360x760 (2.11)
// and the device is 450x965 (2.14), close enough that a fraction preserves the composition where
// fixed dp would not. Both come straight off the artboards -- 470/760 and 168/760.

private const val ARRIVAL_SEAM_FRACTION = 0.618f
private const val PINNED_SEAM_FRACTION = 0.221f

/**
 * The ground is drawn at [ARRIVAL_SEAM_FRACTION] of viewport height, but only its top
 * [PINNED_SEAM_FRACTION] survives once the seam is pinned -- everything below that is where the
 * panel always sits. This is that surviving band, as a fraction of the ground's own height, so
 * anything placed inside it (the coverless watermark) stays visible at every scroll position.
 */
private const val GROUND_SURVIVING_BAND_FRACTION = PINNED_SEAM_FRACTION / ARRIVAL_SEAM_FRACTION

/** The action block's top edge is locked this far above the seam at every scroll position. */
private val BlockTopAboveSeam: Dp = 40.dp
private val BlockWidth: Dp = 56.dp
private val BlockHeightArrival: Dp = 56.dp
private val BlockHeightPinned: Dp = 40.dp

private val SeamThickness: Dp = 2.dp
private val CornerBlockWidth: Dp = 52.dp
private val CornerBlockHeight: Dp = 48.dp

/** The scrim the corner blocks are cut from. Hard-edged, never a disc. */
private const val BLOCK_SCRIM_ALPHA = 0.86f

/** The coverless ground's type: a tonal shift in the field, not a second title. */
private val EmptyGroundTypeSize = 96.sp
private const val EMPTY_GROUND_TYPE_ALPHA = 0.17f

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
 * Direction I+H -- fixed ground, travelling seam.
 *
 * The cover is the GROUND of the screen: it does not scroll, and a band of it survives every
 * scroll position. What moves is the opaque square panel over it, and the 2dp accent seam where
 * they meet is the line the whole page hangs off. The play control straddles that seam -- half on
 * artwork, half on panel -- which is the one deliberate overlap holding the two grounds together.
 * Without it the composition collapses back into plain H.
 *
 * Type is at album scale: the name lowercase at the pivot's own size, trading down to a compact
 * line as the seam travels, and the track numeral promoted to each row's graphic element.
 *
 * Deletes, on top of what the C spike already removed: the scrim discs (square corner blocks now)
 * and the full-width cover-then-title stack that made C read as generic.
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
    val showTrackNumbers = songs.any { it.trackNumber % 1000 > 0 }
    val extended = LocalExtendedColorScheme.current
    val accent = extended.accentColor.color
    val lazyListState = rememberLazyListState()
    var menuExpanded by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val density = LocalDensity.current
        val arrivalSeam = maxHeight * ARRIVAL_SEAM_FRACTION
        val seam =
            rememberDetailSeamState(
                maxSeamPx = with(density) { arrivalSeam.toPx() },
                minSeamPx = with(density) { (maxHeight * PINNED_SEAM_FRACTION).toPx() },
                canCollapseFurther = { lazyListState.canScrollForward },
            )

        // -- The ground ------------------------------------------------------
        // Exactly the arrival seam's height, not the full viewport: cropping real square artwork
        // to a 2.14 viewport would show only 47% of a cover's width. Below this line the panel
        // always covers, so nothing is lost and the crop falls to ~25%.
        AlbumGround(
            albumArtUri = albumArtUri,
            albumName = albumName,
            albumId = albumId,
            height = arrivalSeam,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )

        // -- The panel -------------------------------------------------------
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .panelBelowSeam { seam.seamPx }
                    .background(MaterialTheme.colorScheme.background)
                    .nestedScroll(seam.nestedScrollConnection),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(SeamThickness)
                    .background(accent, RectangleShape),
            )

            AlbumSeamHeader(
                albumName = albumName,
                artist = artist,
                year = year,
                trackCount = songs.size,
                totalDurationMs = songs.sumOf { it.duration },
                collapseFraction = { seam.collapseFraction },
            )

            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = MiniPlayerPeek),
            ) {
                itemsIndexed(songs, key = { _, s -> "song_" + s.id }) { index, song ->
                    AlbumTrackRow(
                        song = song,
                        isPlaying = song.id == currentSongId,
                        onClick = { onSongClick(songs, index) },
                        showTrackNumber = showTrackNumbers,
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
                                        SongMenuAction.AddToPlaylist ->
                                            onAddToPlaylist(listOf(song.id))
                                        else -> {}
                                    }
                                },
                            )
                        },
                    )
                }
            }
        }

        // -- Corner blocks ---------------------------------------------------
        // Hard-edged and anchored to the screen edge, Metro-style. The block is 52dp wide with a
        // centred 20dp glyph, so the glyph's centre lands within 2dp of the 16dp spine's.
        Row(modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding()) {
            CornerBlock(
                onClick = onNavigateBack,
                icon = Icons.Default.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
            )
            Box(Modifier.weight(1f))
            Box {
                CornerBlock(
                    onClick = { menuExpanded = true },
                    icon = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.cd_album_options, albumName),
                )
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

        // -- The straddling play block ---------------------------------------
        // Its top edge is locked BlockTopAboveSeam above the seam, so only its height changes and
        // its overhang below the seam shrinks to zero as it pins -- which is what stops it
        // covering the first track row once collapsed.
        if (songs.isNotEmpty()) {
            val blockTopPx = with(density) { BlockTopAboveSeam.toPx() }
            val arrivalHeightPx = with(density) { BlockHeightArrival.toPx() }
            val pinnedHeightPx = with(density) { BlockHeightPinned.toPx() }
            Row(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = Spacing.lg)
                        .offset { IntOffset(0, (seam.seamPx - blockTopPx).roundToInt()) }
                        .seamHeight {
                            arrivalHeightPx +
                                (pinnedHeightPx - arrivalHeightPx) * seam.collapseFraction
                        },
            ) {
                // Opaque surfaceContainerHigh, not the corner blocks' near-black scrim. This
                // block straddles the seam, so it has to read against THREE grounds and it is the
                // only element that does: arbitrary artwork above, the near-black panel below,
                // and -- on a coverless album -- the surfaceVariant field. The scrim as drawn was
                // the panel's own colour and vanished the moment it crossed; surfaceVariant then
                // vanished into the coverless field instead. This tone clears all three.
                ActionBlock(
                    onClick = { onSongClick(songs.shuffled(), 0) },
                    icon = Icons.Default.Shuffle,
                    contentDescription = stringResource(R.string.cd_library_shuffle),
                    container = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                ActionBlock(
                    onClick = { onSongClick(songs, 0) },
                    icon = Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.cd_play_album, albumName),
                    container = accent,
                    tint = extended.accentColor.onColor,
                )
            }
        }
    }
}

/** Full width, square, fixed. Nothing is written on it -- every glyph gets its own hard block. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AlbumGround(
    albumArtUri: String?,
    albumName: String,
    albumId: Long,
    height: Dp,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val shared =
        if (sharedTransitionScope != null && animatedVisibilityScope != null && albumId != 0L) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = "album_art_" + albumId),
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
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .clipToBounds()
                .then(shared),
        error = { AlbumGroundFallback(albumName) },
    )
}

/**
 * No artwork -- the direction's failure mode, and the one thing the drawings could not show.
 *
 * Drawn with a full-bleed gradient, the artboards hid the question entirely. Built literally, a
 * coverless album gave 596dp -- 62% of the screen -- of flat grey with one small disc icon
 * floating in it, and on a short album the seam can never travel, so it never went away.
 *
 * The answer chosen (2026-08-26) is that the name becomes the ground: set at a scale nothing else
 * in the app reaches, as a TONAL shift in the field rather than as a second title. It is texture,
 * not a heading, and it runs off the right edge the way the pivot's labels do. The seam, the
 * panel and the straddle are all unchanged -- only what the ground is made of changes, so there is
 * still one layout and one behaviour.
 *
 * The field is surfaceVariant, the same one the library's own no-art tiles use, so the two agree.
 *
 * The type sits inside [GROUND_SURVIVING_BAND_FRACTION] of this box, not centred on the whole of
 * it: this box is drawn at the arrival seam's height, but everything below the pinned seam is
 * covered by the panel at every scroll position, so a watermark centred on the full box vanishes
 * the moment the seam pins. Centring within the surviving band instead keeps it legible whether
 * the seam is at arrival or pinned.
 */
@Composable
private fun AlbumGroundFallback(albumName: String) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clipToBounds(),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(GROUND_SURVIVING_BAND_FRACTION),
        ) {
            Text(
                text = albumName.lowercase(Locale.getDefault()),
                style = MaterialTheme.typography.displayLarge,
                fontSize = EmptyGroundTypeSize,
                fontWeight = FontWeight.ExtraLight,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = EMPTY_GROUND_TYPE_ALPHA),
                maxLines = 1,
                softWrap = false,
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = Spacing.lg)
                        // Texture, not a heading. The same string is already in the panel header
                        // at full contrast, and leaving this one in the tree would give TalkBack
                        // -- and onNodeWithText -- two matches for one album name.
                        .clearAndSetSemantics {},
            )
        }
    }
}

@Composable
private fun CornerBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
) {
    HardBlock(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        container = MaterialTheme.colorScheme.background.copy(alpha = BLOCK_SCRIM_ALPHA),
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(CornerBlockWidth).height(CornerBlockHeight),
    )
}

/** Height comes from the parent Row, which travels with the seam. */
@Composable
private fun ActionBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    container: Color,
    tint: Color,
) {
    HardBlock(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        container = container,
        tint = tint,
        modifier = Modifier.width(BlockWidth).fillMaxHeight(),
    )
}

@Composable
private fun HardBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    container: Color,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .background(container, RectangleShape)
                .clickable(onClick = onClick, role = Role.Button),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(IconSize.sm),
        )
    }
}
