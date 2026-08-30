package com.jpishimwe.syncplayer.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.jpishimwe.syncplayer.ui.theme.MotionTokens

// The cover's swatch, scaled straight down. Measured off the 2A artboard: its panel #241B14
// against its swatch #EEB36B is a flat 0.15 multiply, the up-next strip 0.11, the rating cell
// 0.21. Multiplying rather than blending toward black keeps the hue exactly the cover's own,
// which is the whole point of the direction -- the ground has to look sampled, not tinted.
private const val PANEL_SCALE = 0.15f
private const val STRIP_SCALE = 0.11f
private const val CELL_SCALE = 0.21f

private const val SEAM_TRACK_ALPHA = 0.16f
private const val SECONDARY_WARMTH = 0.12f
private const val MUTED_LIFT = 0.48f
private const val MUTED_WARMTH = 0.18f
private const val DIM_ALPHA = 0.62f

// The paused play block. It is lifted a quarter of the way to onSurface rather than set to a
// container token, because the container ramp's own steps are as small as four values and the
// first pass proved that invisible: paused sat on surfaceContainer over a surfaceContainerLow
// panel and read as an absent block rather than a deliberate state. A lift is also the only form
// that survives a dark swatch, where every multiply lands back in the panel.
private const val PAUSED_LIFT = 0.26f
private const val PAUSED_WARMTH = 0.20f

/**
 * Every colour the Now Playing screen paints, in one of two modes.
 *
 * With a cover, the whole set is derived from that cover's own Palette swatch. Without one --
 * "day one" -- it falls back to the theme's neutral surfaces, which is not a compromise but what
 * the day-one artboard literally drew: its panel #1C1B1B is `surfaceContainerLow`, its strip
 * #201F1F is `surfaceContainer`, its seam track #2B2A2A is `surfaceContainerHigh` and its playhead
 * #E5E2E1 is `onSurface`, to the byte. The drawing was made out of the theme.
 *
 * [isArtDerived] is the same question asked structurally: with no swatch the ground stops being a
 * picture and becomes the stepped wash (see `NowPlayingGround`). That wash takes no colour from
 * here at all -- it is built from the theme's container ramp directly, so it is identical for every
 * track and cannot inherit a swatch that happened to survive a failed image load.
 */
@Immutable
data class NowPlayingSkin(
    val panel: Color,
    val strip: Color,
    val cell: Color,
    val pausedBlock: Color,
    val seamTrack: Color,
    val seamProgress: Color,
    val title: Color,
    val secondary: Color,
    val muted: Color,
    val dim: Color,
    val isArtDerived: Boolean,
)

/** Multiplies each channel, holding hue and dropping value. Not a blend toward black. */
private fun Color.scaled(factor: Float): Color =
    Color(red = red * factor, green = green * factor, blue = blue * factor, alpha = 1f)

@Composable
fun rememberNowPlayingSkin(swatch: Color?): NowPlayingSkin {
    val scheme = MaterialTheme.colorScheme
    val target =
        if (swatch == null) {
            NowPlayingSkin(
                panel = scheme.surfaceContainerLow,
                strip = scheme.surfaceContainer,
                cell = scheme.surfaceContainer,
                pausedBlock =
                    lerp(scheme.surfaceContainerLow, scheme.onSurface, PAUSED_LIFT),
                seamTrack = scheme.surfaceContainerHigh,
                seamProgress = scheme.onSurface,
                title = scheme.onSurface,
                secondary = scheme.onSurfaceVariant,
                muted = scheme.outline,
                dim = scheme.outline.copy(alpha = DIM_ALPHA),
                isArtDerived = false,
            )
        } else {
            val panel = swatch.scaled(PANEL_SCALE)
            val muted = lerp(lerp(panel, scheme.onSurface, MUTED_LIFT), swatch, MUTED_WARMTH)
            NowPlayingSkin(
                panel = panel,
                strip = swatch.scaled(STRIP_SCALE),
                cell = swatch.scaled(CELL_SCALE),
                pausedBlock =
                    lerp(lerp(panel, scheme.onSurface, PAUSED_LIFT), swatch, PAUSED_WARMTH),
                seamTrack = scheme.onSurface.copy(alpha = SEAM_TRACK_ALPHA),
                seamProgress = swatch,
                title = scheme.onSurface,
                secondary = lerp(scheme.onSurface, swatch, SECONDARY_WARMTH),
                muted = muted,
                dim = muted.copy(alpha = DIM_ALPHA),
                isArtDerived = true,
            )
        }

    // The fills cross-fade between songs so the ground never snaps from one album's colour to the
    // next. isArtDerived is deliberately not animated: it selects a different ground *structure*,
    // and that swap already rides AnimatedContent's slide.
    val spec = MotionTokens.BackgroundColorCrossFade
    return target.copy(
        panel = animateColorAsState(target.panel, spec, label = "panel").value,
        strip = animateColorAsState(target.strip, spec, label = "strip").value,
        cell = animateColorAsState(target.cell, spec, label = "cell").value,
        pausedBlock = animateColorAsState(target.pausedBlock, spec, label = "pausedBlock").value,
        seamTrack = animateColorAsState(target.seamTrack, spec, label = "seamTrack").value,
        seamProgress = animateColorAsState(target.seamProgress, spec, label = "seamFill").value,
        secondary = animateColorAsState(target.secondary, spec, label = "secondary").value,
        muted = animateColorAsState(target.muted, spec, label = "muted").value,
        dim = animateColorAsState(target.dim, spec, label = "dim").value,
    )
}

/**
 * The cover's dominant swatch, or null when there is no cover or Palette finds nothing usable.
 *
 * The swatch preference order is the one this screen already shipped with. What changed is what
 * comes back: an opaque colour rather than one pre-faded to 30% alpha, because 2A paints an
 * opaque ground out of it instead of a translucent tint over a blur.
 */
@Composable
fun rememberCoverSwatch(albumArtUri: String?): Color? {
    val context = LocalContext.current
    var swatch by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(albumArtUri) {
        if (albumArtUri == null) {
            swatch = null
            return@LaunchedEffect
        }
        swatch =
            try {
                val request =
                    ImageRequest
                        .Builder(context)
                        .data(albumArtUri)
                        .allowHardware(false) // Palette needs a software bitmap
                        .build()
                val loaded = SingletonImageLoader.get(context).execute(request)
                val bitmap: Bitmap? = loaded.image?.toBitmap()
                val found =
                    bitmap?.let {
                        val palette = Palette.from(it).generate()
                        palette.lightVibrantSwatch
                            ?: palette.vibrantSwatch
                            ?: palette.darkVibrantSwatch
                    }
                found?.let { Color(it.rgb) }
            } catch (e: Exception) {
                null
            }
    }
    return swatch
}
