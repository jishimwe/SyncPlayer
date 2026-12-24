package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.ui.theme.MotionTokens

/**
 * Full width, square, fixed ground Album and Artist detail use for their hero art, and Playlist
 * detail when it has a single cover: a single
 * [SubcomposeAsyncImage] cropped to [height], carrying an optional shared-element transition, and
 * falling back to [EmptyNameGround] (inside [GROUND_SURVIVING_BAND_FRACTION]) when there is no
 * art. `AlbumGround` and `ArtistGround` were two near-identical private copies of this same shape,
 * differing only in the content description, the fallback [name], and whether/how the
 * shared-element key is built (issue #72). [sharedElementKey] carries that: pass `null` to opt the
 * caller out of the shared-element transition entirely (Album does this when it has no key). A
 * `null` [contentDescription] marks the art as decorative and keeps it out of TalkBack.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun DetailGround(
    artUri: String?,
    contentDescription: String?,
    name: String,
    height: Dp,
    sharedElementKey: String?,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val shared =
        if (sharedTransitionScope != null &&
            animatedVisibilityScope != null &&
            sharedElementKey != null
        ) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = sharedElementKey),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> MotionTokens.SharedElementBoundsSpec },
                )
            }
        } else {
            Modifier
        }

    SubcomposeAsyncImage(
        model = artUri,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .clipToBounds()
                .then(shared),
        error = {
            EmptyNameGround(
                name = name,
                modifier = Modifier.fillMaxSize(),
                survivingBandFraction = GROUND_SURVIVING_BAND_FRACTION,
            )
        },
    )
}
