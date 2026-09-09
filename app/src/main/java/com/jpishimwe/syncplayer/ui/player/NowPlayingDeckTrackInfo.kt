package com.jpishimwe.syncplayer.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.MotionTokens

/**
 * The title block, moving with the card without becoming one.
 *
 * A [DeckTextShift] nudge in the card's own direction plus a fade, on the card's own timing. It is
 * deliberately not a second card: rememberNowPlayingSkin returns one skin whose fills cross-fade
 * over 600ms, so an opaque per-song ground here would need a second, non-animated skin -- and a
 * rectangle of a different panel colour sliding through this band would contradict 2A's "below the
 * seam, ONE flat opaque panel".
 *
 * contentKey on the id is what stops a rating tap, or the placeholder-to-database swap, from
 * replaying this. That is half of #108's mechanism 5; the card stack above is the other half.
 */
@Composable
fun NowPlayingDeckTrackInfo(
    song: Song?,
    move: DeckMove,
    skin: NowPlayingSkin,
    modifier: Modifier = Modifier,
) {
    val shiftPx = with(LocalDensity.current) { DeckTextShift.roundToPx() }
    AnimatedContent(
        targetState = song,
        contentKey = { it?.id },
        transitionSpec = {
            val direction = if (move == DeckMove.PEEL) -1 else 1
            val enter =
                slideInHorizontally(MotionTokens.deckTextIn()) { shiftPx * direction } +
                    fadeIn(MotionTokens.deckTextIn())
            val exit =
                slideOutHorizontally(MotionTokens.deckTextOut()) { -shiftPx * direction } +
                    fadeOut(MotionTokens.deckTextOut())
            // Every line in the block is single-line by construction, so the slot height never
            // changes between songs and this animates nothing today. It is here so a future
            // two-line title cannot silently start shifting the transport group underneath.
            (enter togetherWith exit) using SizeTransform(clip = false)
        },
        label = "deckTrackInfo",
        modifier = modifier,
    ) { target ->
        NowPlayingTrackInfo(song = target, skin = skin)
    }
}
