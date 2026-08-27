package com.jpishimwe.syncplayer.ui.artistdetail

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
import androidx.compose.ui.res.pluralStringResource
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
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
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
import com.jpishimwe.syncplayer.util.formatDuration
import java.util.Locale
import kotlin.math.roundToInt

// -- Proportions -------------------------------------------------------------
//
// Identical fractions and dp constants to Album detail's own I+H build -- both artboards come off
// the same 360x760 canvas, so the same fraction-of-viewport-height technique preserves the
// composition on the 450x965 device. See AlbumDetailScreen.kt's own comment for the derivation.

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

/**
 * Direction I+H -- fixed ground, travelling seam. Same vocabulary as `AlbumDetailScreenContent`,
 * reused rather than re-derived: read that file's kdoc for the shared mechanics (the seam, the
 * straddling play block, the corner blocks). What differs here follows from what this screen is
 * about -- a body of work, not one release -- rather than from a different composition:
 *
 * - **Albums lead.** The Albums facet opens first; Songs is a facet away. The pre-restyle screen
 *   defaulted to Songs and hid the albums grid behind a tab, which the drawing calls backwards
 *   for a screen whose subject is an artist's whole catalogue.
 * - **The facet switch survives pinning; the meta fact does not.** You can't act on "6 albums ·
 *   40 songs", but you can act on which list you're looking at -- so the switch (in
 *   [ArtistSeamHeader]) is what's still there once the header compacts.
 * - **No track numeral.** It only ever meant "position within this album"; there's no equivalent
 *   ordinal across an artist's catalogue, so the leading slot becomes artwork instead (each row's
 *   own album cover), in [ArtistCatalogRow].
 * - **A missing artist photo is the edge case, not the common one.** `SongDao`'s artist query
 *   coalesces the stored portrait URL to the newest `albumArtUri` among the artist's songs, so an
 *   artist with no fetched portrait still resolves to a cover as long as any of their tracks
 *   carries album art. [ArtistGroundFallback] is reached only when even that turns up nothing.
 */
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
    // Albums leads by default (see the class kdoc). Exposed rather than hard-coded so the Songs
    // facet's row shape -- album-name subtitle in prose weight -- is previewable and testable
    // without a synthetic click-through; real navigation never passes anything but the default.
    initialFacet: ArtistSubTab = ArtistSubTab.Albums,
) {
    var selectedFacet by remember { mutableStateOf(initialFacet) }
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
        ArtistGround(
            artistArtUri = artist?.artUri,
            artistName = artistName,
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

            ArtistSeamHeader(
                artistName = artistName,
                albumCount = albums.size,
                songCount = songs.size,
                selectedFacet = selectedFacet,
                onFacetChanged = { selectedFacet = it },
                collapseFraction = { seam.collapseFraction },
            )

            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = MiniPlayerPeek),
            ) {
                when (selectedFacet) {
                    ArtistSubTab.Albums -> {
                        itemsIndexed(albums, key = { _, a -> "album_" + a.id }) { _, album ->
                            val albumSongs = songs.filter { it.albumId == album.id }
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
                                trailingFigure = formatDuration(albumSongs.sumOf { it.duration }),
                                // The standing decision lists where the semantic accent may
                                // appear, and an album row is not on that list -- but the
                                // artboard marks the album containing the current song this way,
                                // so this spike builds it as drawn and the report says whether
                                // the standing decision should grow a fourth place or this should
                                // come back out.
                                isPlaying = album.id == currentAlbumId,
                                onClick = { onAlbumClick(album.id, album.name) },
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
                            ArtistCatalogRow(
                                imageUri = song.albumArtUri,
                                imageContentDescription =
                                    stringResource(R.string.cd_album_art, song.album),
                                title = song.title,
                                subtitle = song.album,
                                trailingFigure = formatDuration(song.duration),
                                isPlaying = song.id == currentSongId,
                                onClick = { onSongClick(songs, index) },
                                trailing = {
                                    SongMenuOverflow(
                                        actions =
                                            listOf(
                                                SongMenuAction.PlayNext,
                                                SongMenuAction.AddToQueue,
                                                SongMenuAction.AddToPlaylist,
                                                SongMenuAction.GoToAlbum,
                                            ),
                                        onAction = { action ->
                                            when (action) {
                                                SongMenuAction.PlayNext -> onPlayNext(song)
                                                SongMenuAction.AddToQueue -> onAddToQueue(song)
                                                SongMenuAction.GoToAlbum ->
                                                    onAlbumClick(song.albumId, song.album)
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
            }
        }

        // -- Corner blocks ---------------------------------------------------
        // Hard-edged and anchored to the screen edge, Metro-style, duplicated verbatim from
        // Album detail's CornerBlock/ActionBlock/HardBlock rather than shared -- see the file
        // header note on why this trio stays local to each screen for now.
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
                    contentDescription = stringResource(R.string.cd_artist_options, artistName),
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
        // Plays/shuffles ALL of the artist's songs regardless of which facet is showing, matching
        // what the pre-restyle ArtistSubTabHeader's shuffle/play-all already did.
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
                    contentDescription = stringResource(R.string.cd_play_artist, artistName),
                    container = accent,
                    tint = extended.accentColor.onColor,
                )
            }
        }
    }
}

/**
 * Full width, square, fixed -- the artist photo. No disc, no circular crop, unlike the round
 * `CircularArtistImage` the library grid draws for the same artist: square is the standing
 * decision, and here it means the same hard crop the album cover gets on Album detail.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ArtistGround(
    artistArtUri: String?,
    artistName: String,
    height: Dp,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val shared =
        if (sharedTransitionScope != null && animatedVisibilityScope != null) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = "artist_art_$artistName"),
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }
        } else {
            Modifier
        }

    SubcomposeAsyncImage(
        model = artistArtUri,
        contentDescription = stringResource(R.string.cd_artist_photo, artistName),
        contentScale = ContentScale.Crop,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .clipToBounds()
                .then(shared),
        error = { ArtistGroundFallback(artistName) },
    )
}

/**
 * No photo, and no cover to fall back to -- the edge case, not the common one. `SongDao`'s artist
 * query coalesces the stored portrait URL to the newest `albumArtUri` among the artist's songs, so
 * this is reached only when nothing fetched a portrait and none of the artist's tracks carry
 * embedded album art either. Same fix Album detail found for a missing cover: the ground
 * stays a committed flat field (never a gradient, never a placeholder glyph) and the name
 * becomes the ground -- texture, not a second heading, bleeding off the right edge exactly as
 * the pivot's labels do. Duplicated from `AlbumGroundFallback` rather than shared -- see the
 * file header note.
 *
 * The type sits inside [GROUND_SURVIVING_BAND_FRACTION] of this box, not centred on the whole of
 * it: this box is drawn at the arrival seam's height, but everything below the pinned seam is
 * covered by the panel at every scroll position, so a watermark centred on the full box vanishes
 * the moment the seam pins. Centring within the surviving band instead keeps it legible whether
 * the seam is at arrival or pinned.
 */
@Composable
private fun ArtistGroundFallback(artistName: String) {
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
                text = artistName.lowercase(Locale.getDefault()),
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
                        // -- and onNodeWithText -- two matches for one artist name.
                        .clearAndSetSemantics {},
            )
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
                    .size(48.dp)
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
