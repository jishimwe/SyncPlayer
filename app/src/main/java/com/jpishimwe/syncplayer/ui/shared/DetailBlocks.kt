package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import com.jpishimwe.syncplayer.R
import kotlin.math.roundToInt

// ── Seam block rows ──────────────────────────────────────────────────────────
//
// One level up from the [CornerBlock] / [ActionBlock] primitives in DetailSeam.kt: the ROWS the
// I+H detail screens (Album, Artist, Playlist) build from them. Each screen carried its own copy.
// The straddling pair was identical in all three bar the play block's content description, and
// Album's and Artist's corner rows identical bar the overflow's -- the same sibling drift DEBT-2
// (#36) chased out of `LetterHeader` and VIS-33 out of the primitives themselves. #37's split then
// moved those copies into brand-new files, where SonarCloud scored them as duplication on new
// code. One definition now, beside the primitives and the geometry they read.
//
// Playlist detail keeps its own corner row: it carries an add-songs block and an optional export
// overflow, so only the back block and the spacer would be shared -- too little to be worth a slot
// API.

/**
 * The back / overflow corner row: hard-edged and anchored to the screen edge, Metro-style. Each
 * block is 52dp wide with a centred 20dp glyph, so the glyph's centre lands within 2dp of the
 * 16dp spine's.
 *
 * [optionsContentDescription] names the subject the overflow acts on (`cd_album_options`,
 * `cd_artist_options`), which is the only thing that differed between the copies. [onMergeArtist] is
 * the artist page's own extra item (#154).
 */
@Composable
internal fun DetailCornerBlocks(
    optionsContentDescription: String,
    onNavigateBack: () -> Unit,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onAddAllToPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    onMergeArtist: (() -> Unit)? = null,
) {
    Row(modifier = modifier.fillMaxWidth().statusBarsPadding()) {
        CornerBlock(
            onClick = onNavigateBack,
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.cd_back),
        )
        Box(Modifier.weight(1f))
        Box {
            CornerBlock(
                onClick = { onMenuExpandedChange(true) },
                icon = Icons.Default.MoreVert,
                contentDescription = optionsContentDescription,
            )
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { onMenuExpandedChange(false) },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_add_all_to_playlist)) },
                    onClick = {
                        onMenuExpandedChange(false)
                        onAddAllToPlaylist()
                    },
                )
                if (onMergeArtist != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_merge_artist)) },
                        onClick = {
                            onMenuExpandedChange(false)
                            onMergeArtist()
                        },
                    )
                }
            }
        }
    }
}

/**
 * The straddling shuffle + play pair, positioned relative to the travelling seam.
 *
 * Its top edge is locked [BlockTopAboveSeam] above the seam, so only its height changes and its
 * overhang below the seam shrinks to zero as it pins -- which is what stops it covering the first
 * row of the list once collapsed.
 *
 * The play block is opaque `surfaceContainerHigh`, not the corner blocks' near-black scrim. This
 * block straddles the seam, so it has to read against THREE grounds and it is the only element
 * that does: arbitrary artwork above, the near-black panel below, and -- on a coverless subject --
 * the surfaceVariant field. The scrim as drawn was the panel's own colour and vanished the moment
 * it crossed; surfaceVariant then vanished into the coverless field instead. This tone clears all
 * three.
 *
 * [playContentDescription] names what play acts on (`cd_play_album`, `cd_play_artist`,
 * `cd_play_playlist`) -- the only thing that differed between the copies. Playlist detail's play
 * block plays ALL of the playlist, and Artist detail's plays ALL of the artist's songs regardless
 * of which facet is showing, matching what the pre-restyle `ArtistSubTabHeader` did.
 */
@Composable
internal fun DetailActionBlocks(
    playContentDescription: String,
    accent: Color,
    onAccentColor: Color,
    seam: DetailSeamState,
    onShuffleClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val blockTopPx = with(density) { BlockTopAboveSeam.toPx() }
    val arrivalHeightPx = with(density) { BlockHeightArrival.toPx() }
    val pinnedHeightPx = with(density) { BlockHeightPinned.toPx() }
    Row(
        modifier =
            modifier
                .offset { IntOffset(0, (seam.seamPx - blockTopPx).roundToInt()) }
                .seamHeight {
                    arrivalHeightPx +
                        (pinnedHeightPx - arrivalHeightPx) * seam.collapseFraction
                },
    ) {
        ActionBlock(
            onClick = onShuffleClick,
            icon = Icons.Default.Shuffle,
            contentDescription = stringResource(R.string.cd_library_shuffle),
            container = MaterialTheme.colorScheme.surfaceContainerHigh,
            tint = MaterialTheme.colorScheme.onSurface,
        )
        ActionBlock(
            onClick = onPlayClick,
            icon = Icons.Default.PlayArrow,
            contentDescription = playContentDescription,
            container = accent,
            tint = onAccentColor,
        )
    }
}
