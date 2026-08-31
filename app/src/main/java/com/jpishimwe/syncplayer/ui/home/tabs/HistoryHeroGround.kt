package com.jpishimwe.syncplayer.ui.home.tabs

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.Spacing
import java.util.Locale

/** One flip runs 0 -> 180 in this long, halved and swapped at the 90 crossing. */
private const val FLIP_DURATION_MS = 900

// Cell fractions, straight off Synthesis.dc.html's pixel spec: A is 216x248 of the 360x760
// drawing's 248dp hero, B is 144x150, C is 144x98 -- B and C share A's right edge and stack.
// NOTE: the plan doc's prose ("the lead cell is twice the other two's combined area") is a
// rounding of these pixels, not exact -- 216*248=53,568 against B+C's 144*150+144*98=35,712 is a
// 1.5x ratio, not 2x. Built to the literal pixel spec here rather than forced to a literal 2x,
// since the drawing's numbers are the authority and the prose is describing them approximately.
private const val CELL_A_WIDTH_FRACTION = 216f / 360f
private const val CELL_B_HEIGHT_FRACTION = 150f / 248f
private const val CELL_C_HEIGHT_FRACTION = 98f / 248f

private val EmptyGroundTypeSize = 96.sp
private const val EMPTY_GROUND_TYPE_ALPHA = 0.17f

/**
 * True exactly when [current]'s leading item is a different song than [previous]'s -- the signal
 * this screen uses for "a play landed" (docs/features/screen-refinement/history-tab-plan.md).
 * `ListeningHistoryDao.getRecentlyPlayed` already orders newest-first (`ORDER BY MAX(playedAt)
 * DESC`), so a changed leading id IS a new play, with no new query or event bus needed -- this
 * only compares two emissions of the flow the screen already collects.
 *
 * Pure and separately testable from the animation it drives, unlike `CollageFlipScheduler`'s
 * `Random`-seeded loop, which this deliberately does not adapt (see the plan doc's "Two things are
 * new, one taken from each of two of the four narrowed directions").
 */
internal fun newPlayLanded(
    previous: List<Song>,
    current: List<Song>,
): Boolean {
    val newLead = current.firstOrNull() ?: return false
    val oldLead = previous.firstOrNull() ?: return true
    return newLead.id != oldLead.id
}

/**
 * The History hero: three fixed panels of real covers, A leading, flipping in a new cover exactly
 * when [recentSongs]' leading item changes -- a real play landing past
 * `PlayerRepositoryImpl.startPositionUpdates`'s existing `min(150_000L, duration * 70 / 100)`
 * threshold -- with B and C sliding down one slot. Nothing moves otherwise.
 *
 * The flip's rendering technique (a single `Animatable` run 0 -> 180, halved and swapped at the 90
 * crossing via [rotationYFor]) is borrowed from `PlaylistCollageGround`; the *scheduling* is not --
 * there is no scheduler here, only a comparison of two emissions of the same flow the screen
 * already collects (see [newPlayLanded]).
 *
 * [isActivePage] gates the flip's animation on the pager having settled on this tab: a cover
 * should never visibly flip while another library tab is on screen. The comparison in
 * [newPlayLanded] still runs regardless, so a play landing while another tab is open is not
 * missed -- only its animation is suppressed, and the mosaic snaps straight to the new order the
 * next time this composable observes the change.
 */
@Composable
internal fun HistoryHeroGround(
    recentSongs: List<Song>,
    height: Dp,
    isActivePage: Boolean,
    modifier: Modifier = Modifier,
) {
    val initialCovers =
        remember {
            val distinct = recentSongs.mapNotNull { it.albumArtUri }.distinct()
            List(3) { index -> distinct.getOrNull(index) ?: distinct.firstOrNull() }
        }

    if (initialCovers[0] == null) {
        HistoryHeroFallback(height = height, modifier = modifier)
        return
    }

    var cellA by remember { mutableStateOf(initialCovers[0]) }
    var cellB by remember { mutableStateOf(initialCovers[1]) }
    var cellC by remember { mutableStateOf(initialCovers[2]) }
    var previousSongs by remember { mutableStateOf(recentSongs) }

    val rotation = remember { Animatable(0f) }
    var flipping by remember { mutableStateOf(false) }

    // Android has no prefers-reduced-motion; the platform equivalent is a zero animator duration
    // scale, read the same way `PlaylistCollageGround` reads it.
    val context = LocalContext.current
    val reduceMotion =
        remember {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }

    LaunchedEffect(recentSongs, isActivePage) {
        val landed = newPlayLanded(previousSongs, recentSongs)
        previousSongs = recentSongs
        if (!landed) return@LaunchedEffect
        val incoming = recentSongs.firstOrNull()?.albumArtUri ?: return@LaunchedEffect
        if (incoming == cellA) return@LaunchedEffect

        if (!isActivePage || reduceMotion) {
            // Not on screen, or motion is off -- snap straight to the new order rather than
            // running (or queuing) an animation nobody will see.
            cellC = cellB
            cellB = cellA
            cellA = incoming
            return@LaunchedEffect
        }

        flipping = true
        rotation.snapTo(0f)
        rotation.animateTo(
            targetValue = 180f,
            animationSpec = tween(FLIP_DURATION_MS, easing = MotionTokens.EasingStandard),
        ) {
            // Swap the whole mosaic at the crossing, once.
            if (value >= 90f && cellA != incoming) {
                cellC = cellB
                cellB = cellA
                cellA = incoming
            }
        }
        rotation.snapTo(0f)
        flipping = false
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .clearAndSetSemantics {},
    ) {
        BoxWithConstraints {
            val w = maxWidth
            val h = maxHeight
            val bWidth = w - w * CELL_A_WIDTH_FRACTION
            val bHeight = h * CELL_B_HEIGHT_FRACTION

            // Cell A -- leads, full hero height, and the only cell that ever flips. The
            // `surfaceVariant` background and `SubcomposeAsyncImage`'s `error` slot are the fix
            // for the "solid black cell" bug: a cover with a bad-but-non-null `albumArtUri` (a
            // deleted file, a revoked permission, corrupt embedded art) is not caught by the
            // pool's `mapNotNull` above -- that only excludes a literal null -- and Coil renders
            // nothing for a URI it fails to decode. Plain `AsyncImage` left that as an unpainted,
            // transparent cell, which read as solid black against this screen's near-black
            // background. See [HistoryHeroCellFallback]'s kdoc for why this reuses `AlbumItem`'s
            // grid-tile treatment rather than [HistoryHeroFallback]'s whole-ground one.
            Box(
                Modifier
                    .size(width = w * CELL_A_WIDTH_FRACTION, height = h)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                SubcomposeAsyncImage(
                    model = cellA,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier.fillMaxSize().graphicsLayer {
                            if (flipping) {
                                rotationY = rotationYFor(rotation.value)
                                cameraDistance = 8f * density
                            }
                        },
                    error = { HistoryHeroCellFallback(Modifier.fillMaxSize()) },
                )
            }
            // Cell B -- top right.
            Box(
                Modifier
                    .offset(x = w * CELL_A_WIDTH_FRACTION)
                    .size(width = bWidth, height = bHeight)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                SubcomposeAsyncImage(
                    model = cellB,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = { HistoryHeroCellFallback(Modifier.fillMaxSize()) },
                )
            }
            // Cell C -- bottom right.
            Box(
                Modifier
                    .offset(x = w * CELL_A_WIDTH_FRACTION, y = bHeight)
                    .size(width = bWidth, height = h * CELL_C_HEIGHT_FRACTION)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                SubcomposeAsyncImage(
                    model = cellC,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = { HistoryHeroCellFallback(Modifier.fillMaxSize()) },
                )
            }
        }
    }
}

/**
 * Halves a 0..180 flip about the 90 crossing -- identical to `PlaylistCollageGround`'s own
 * function of the same name, duplicated rather than shared since that file is `internal` to the
 * playlists package.
 */
private fun rotationYFor(progress: Float): Float =
    if (progress <=
        90f
    ) {
        progress
    } else {
        progress - 180f
    }

/**
 * One cell's own cover failed to decode -- a bad-but-non-null `albumArtUri` (deleted file, revoked
 * permission, corrupt embedded art), the "unloadable" half of the solid-black-cell bug this fixes
 * (see the call sites' comment). This is a single ~100-250dp cell, not the whole ground, so it does
 * NOT reuse [HistoryHeroFallback]'s name-as-texture treatment -- that composable is sized and
 * centred for the full hero when there is no cover anywhere, and drawing "history" cramped into a
 * single small cell, up to three times over, does not fit cleanly the way the plan doc's Bug 1
 * write-up anticipated it might not. What it does reuse is `AlbumItem`'s own grid-tile fallback
 * treatment (`surfaceVariant` ground, an `onSurfaceVariant`-tinted `Icons.Default.Album` glyph) --
 * the same disc `SongItem`/`ArtistCatalogRow` show for a missing row cover, but tinted and pulled
 * in from the edges rather than cropped edge-to-edge, so a hero-sized cell doesn't blow the glyph
 * up into another solid shape. (`AlbumItem` centres its glyph at a fraction of the tile; this cell
 * insets with `Spacing.xl` padding -- either way it reads as a mark, not a full-bleed disc.)
 */
@Composable
private fun HistoryHeroCellFallback(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Default.Album,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(Spacing.xl),
    )
}

/**
 * No embedded art anywhere in `recentSongs` -- an edge case none of the drawn mockups show (they
 * all draw real covers), added here on the same precedent Album/Artist detail set for a missing
 * cover: the ground stays a committed flat field and a name becomes texture rather than a second
 * heading. "history" is the name here, since the mosaic itself has no single title the way an
 * album or artist ground does.
 */
@Composable
private fun HistoryHeroFallback(
    height: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clipToBounds(),
    ) {
        Text(
            text =
                stringResource(
                    R.string.history_hero_fallback_label,
                ).lowercase(Locale.getDefault()),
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
                    .clearAndSetSemantics {},
        )
    }
}
