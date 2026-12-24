package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.nextSongTitle
import com.jpishimwe.syncplayer.ui.player.rememberCoverSwatch
import com.jpishimwe.syncplayer.ui.theme.AppShapes
import com.jpishimwe.syncplayer.ui.theme.TouchTarget
import com.jpishimwe.syncplayer.util.formatRemainingTime

// The bar's sub-composables (cover, bands, seam) live in MiniPlayerSections.kt, and the pure
// layout/formatting helpers in MiniPlayerHelpers.kt -- split out of this file along the seam the
// queue rebuild used (issue #37).

// Referenced by other files for bottom padding calculations.
// Full-bleed: the pill's own margin is gone, so peek == the bar's content height.
// The navigation-bar inset is added separately where it's needed (NavGraph.kt).
val MiniPlayerHeight = 80.dp
val MiniPlayerPeek = MiniPlayerHeight

/**
 * The true bottom inset a scrolling list must reserve so its last row clears the bar, issue #46.
 *
 * [MiniPlayerPeek] alone under-counts: the bar draws its own trailing `Spacer` -- the
 * [MINI_PLAYER_NAV_INSET_TEST_TAG] one, around the `navigationBarInset > 0.dp` branch below --
 * that continues the bar's ground colour down through the navigation-bar inset. That Spacer is
 * real bar height a list sitting behind it must also clear, and [MiniPlayerPeek] never counted it
 * (by design -- see its own comment), so every list that padded by [MiniPlayerPeek] alone left its
 * final row sitting under the bar by the navigation-bar inset itself, roughly 48dp on three-button
 * navigation.
 *
 * [isPlayerVisible] matters because the bar's presence is conditional (`playerState.currentSong !=
 * null` in `NavGraph.kt`): with nothing loaded the bar is not in the tree at all, so a list that
 * always reserved [MiniPlayerHeight] plus the inset was leaving 80dp of dead space below its last
 * row for no reason. With nothing playing this returns just the navigation-bar inset -- the amount
 * every edge-to-edge screen must reserve regardless of the bar.
 *
 * [isSelecting] is for a list that select mode's bar floats over: that bar shows with nothing
 * playing too (#234). A list with the bar below it, like the Home tabs, leaves it false.
 */
@Composable
fun rememberMiniPlayerInset(
    isPlayerVisible: Boolean,
    isSelecting: Boolean = false,
): Dp {
    val navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Select mode's bar takes the mini player's place, and outgrows it at a large font scale.
    val barHeight = maxOf(MiniPlayerHeight, selectionBarHeight())
    val hasBar = isPlayerVisible || isSelecting
    return if (hasBar) barHeight + navigationBarInset else navigationBarInset
}

private val HairlineWidth = 1.dp

/**
 * The three horizontal bands of the bar. They must sum to [MiniPlayerHeight].
 *
 * With nothing queued the NEXT band is not rendered at all and NOW takes its height as well
 * ([NowBandHeightSolo] == [NowBandHeight] + [NextBandHeight]), so the seam stays 3dp and lands on
 * the bar's bottom edge instead of floating 29dp above an empty slot.
 *
 * NOW is exactly 48dp -- the Material touch-target minimum -- so the transport controls' 48dp hit
 * targets fit it without clipping; the 2dp that gave gets handed to NEXT (27 -> 29dp), the most
 * that disclosure band can grow inside a fixed 80dp bar that must also seat a 48dp NOW and the
 * 3dp seam. DRIFT-4.
 */
private val NowBandHeight: Dp = TouchTarget
private val NextBandHeight: Dp = 29.dp
private val NowBandHeightSolo: Dp = NowBandHeight + NextBandHeight

/** The cover is the bar's left boundary: a hard 80dp square spanning every band. */
private val CoverSize: Dp = MiniPlayerHeight

/** The unfilled seek track. `onSurface` at this alpha is the artboard's rgba(255,255,255,.16). */
private const val SEAM_TRACK_ALPHA = 0.16f

// SEAM_MIN_CONTRAST and the seam/scrim contrast helpers (relativeLuminance, contrastRatio,
// seamFillForContrast) live in ContrastUtils.kt so LibraryTile can share them without depending
// on this file. Same package -- they resolve unqualified.

// The bar is almost entirely geometry and colour, and neither reaches the semantics tree -- the
// blind spot the library restyle documented after shipping an inverted play/pause glyph. These
// tags are what lets the instrumented suite MEASURE the band split and the seam fill instead of
// asserting that some text happens to be present.

/** The 80dp cover square, art or fallback disc. */
const val MINI_PLAYER_COVER_TEST_TAG = "mini_player_cover"

/** The NOW band: 48dp with a NEXT band below it, 77dp without. */
const val MINI_PLAYER_NOW_BAND_TEST_TAG = "mini_player_now_band"

/** The full-width unfilled seek track, always present. */
const val MINI_PLAYER_SEAM_TEST_TAG = "mini_player_seam"

/** The played portion of the seam. Width over the track's width is the progress fraction. */
const val MINI_PLAYER_SEAM_FILL_TEST_TAG = "mini_player_seam_fill"

/** The NEXT band. Absent from the tree entirely when nothing is queued. */
const val MINI_PLAYER_NEXT_BAND_TEST_TAG = "mini_player_next_band"

/** The navigation-bar inset below the bar. Carries the NEXT band's tap target when queued. */
const val MINI_PLAYER_NAV_INSET_TEST_TAG = "mini_player_nav_inset"

/**
 * Direction DF1 -- "the line between now and next". Now Playing 2A's collapsed peer.
 *
 * The bar is a cover and two stacked bands, and **the seek bar is the line between the bands**: a
 * 3dp rule filled left to right from the cover's own Palette swatch, so the playhead literally
 * advances from the now-playing information toward the what's-next information. NOW sits on
 * `surfaceContainerHigh`, NEXT one rung down on `surfaceContainer`; what separates them is ground
 * colour, not a border.
 *
 * The semantic accent appears nowhere. The screen-refinement standing decisions sanction the
 * accent on this component's progress underline, and this direction deliberately overrides that
 * to match 2A, which took the accent off the player entirely. The only colour in the bar is the
 * swatch-filled seam.
 *
 * There is no skip-previous. It lives in the full-screen player and on the horizontal swipe; at
 * 80dp the bar buys more from a legible NEXT band than from a third control.
 *
 * The cover is flush to the screen's left edge rather than on the shared 16dp spine. That is a
 * knowing exception for this component: its precedent is 2A's full-bleed cover directly above it,
 * not the library rows beside it.
 */
@Composable
fun MiniPlayer(
    uiState: PlayerUiState,
    onEvent: (PlayerEvent) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    navigationBarInset: Dp = 0.dp,
    onOpenQueue: () -> Unit = {},
) {
    val isPlaying = uiState.playbackState == PlaybackState.PLAYING

    val fraction = progressFraction(uiState.currentPosition, uiState.duration)
    val upNext = uiState.upNextCount
    val nextTitle = nextSongTitle(uiState.queue, uiState.nextQueueIndex)
    // Gated on the title alone. Pairing it with a count derived from the TIMELINE used to drop the
    // whole NEXT band -- and collapse the bar to its solo height -- whenever shuffle left the
    // playhead on the last timeline item, which says nothing about whether a next track exists.
    val hasNext = nextTitle != null

    val scheme = MaterialTheme.colorScheme
    val hairlineColor = scheme.outlineVariant
    val openNowPlayingLabel = stringResource(R.string.cd_open_now_playing)
    val openQueueLabel = stringResource(R.string.cd_mini_open_queue)

    // The bar's ground is its BOTTOM band's colour, so the navigation-bar inset below the content
    // continues whichever band actually reaches the bar's edge.
    val groundColor = if (hasNext) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest

    val seamTrack = scheme.onSurface.copy(alpha = SEAM_TRACK_ALPHA)

    // The same swatch source 2A derives its whole ground from, used here for one 3dp rule.
    // Null -- no art, or Palette finding nothing usable -- falls to a neutral rather than to the
    // accent, so a cover that fails to load costs the playhead its colour but not its readout. A
    // swatch that survives but reads too faint against the track is lifted toward onSurface until
    // it clears SEAM_MIN_CONTRAST; the neutral end is still never the accent.
    val swatch = rememberCoverSwatch(uiState.currentSong?.albumArtUri)
    // Position updates every 500ms (PlayerRepositoryImpl), which recomposes this whole bar twice a
    // second -- but the seam fill only ever depends on these four inputs, none of which move on
    // that clock. Unmemoised, every one of those recompositions re-ran seamFillForContrast's
    // 10-iteration bisection (up to ~60 Float.pow calls) for a colour that had not changed (#63).
    val seamFill =
        remember(swatch, seamTrack, groundColor, scheme.onSurface) {
            swatch?.let {
                seamFillForContrast(it, seamTrack.compositeOver(groundColor), scheme.onSurface)
            } ?: scheme.onSurfaceVariant
        }

    Surface(
        tonalElevation = 1.dp,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.none)
                    .background(groundColor)
                    // Over the content, not behind it. Every band and the cover paint their own
                    // ground across the bar's full width, so a hairline drawn behind them is covered
                    // by the NOW band and never reaches the screen -- which is precisely what the
                    // first device capture of this spike showed. The old bar got away with
                    // drawBehind because its single content Box had no background of its own.
                    .drawWithContent {
                        drawContent()
                        drawLine(
                            color = hairlineColor,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, 0f),
                            strokeWidth = HairlineWidth.toPx(),
                        )
                    },
        ) {
            Row(modifier = Modifier.fillMaxWidth().height(MiniPlayerHeight)) {
                MiniPlayerCover(
                    albumArtUri = uiState.currentSong?.albumArtUri,
                    modifier =
                        Modifier
                            .size(CoverSize)
                            .testTag(MINI_PLAYER_COVER_TEST_TAG)
                            .clickable(onClickLabel = openNowPlayingLabel, onClick = onClick),
                )

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    MiniPlayerNowBand(
                        title = uiState.currentSong?.title.orEmpty(),
                        remaining = formatRemainingTime(uiState.currentPosition, uiState.duration),
                        isPlaying = isPlaying,
                        stacked = !hasNext,
                        onEvent = onEvent,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(if (hasNext) NowBandHeight else NowBandHeightSolo)
                                .testTag(MINI_PLAYER_NOW_BAND_TEST_TAG)
                                .background(scheme.surfaceContainerHighest)
                                .clickable(onClickLabel = openNowPlayingLabel, onClick = onClick),
                    )

                    MiniPlayerSeam(
                        fraction = fraction,
                        track = seamTrack,
                        fill = seamFill,
                    )

                    if (hasNext) {
                        MiniPlayerNextBand(
                            nextTitle = nextTitle.orEmpty(),
                            upNextCount = upNext,
                            onOpenQueue = onOpenQueue,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(NextBandHeight)
                                    .testTag(MINI_PLAYER_NEXT_BAND_TEST_TAG)
                                    .background(scheme.surfaceContainerHigh),
                        )
                    }
                }
            }

            if (navigationBarInset > 0.dp) {
                // The inset paints the bottom band's colour (via the Column background) and, when there
                // is a NEXT band, it also opens the queue: the visible band is only 29dp and the dead
                // inset directly below it was swallowing near-misses. Contiguous, same colour, same
                // action -- the band and the inset are one target rather than 29dp. On gesture nav the
                // inset alone clears 48dp; on 3-button nav the pair lands a little short, the residual
                // the 80dp bar forces on a disclosure (not action) target. DRIFT-4.
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .height(navigationBarInset)
                        .testTag(MINI_PLAYER_NAV_INSET_TEST_TAG)
                        .then(
                            if (hasNext) {
                                Modifier.clickable(
                                    onClickLabel = openQueueLabel,
                                    onClick = onOpenQueue,
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}
