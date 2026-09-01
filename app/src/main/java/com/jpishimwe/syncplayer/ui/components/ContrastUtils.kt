package com.jpishimwe.syncplayer.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The seam fill wants at least this WCAG contrast ratio against the track it sits on. 3:1 is the
 * threshold for graphical objects, and a 3dp rule is exactly that. A saturated mid-luminance
 * swatch -- a purple cover measured 1.11:1 in the DF1 device capture -- otherwise reads by hue
 * alone and disappears in greyscale, breaking the standing rule that playing state survives it.
 */
internal const val SEAM_MIN_CONTRAST = 3f

/** WCAG relative luminance of an opaque sRGB colour. */
internal fun relativeLuminance(color: Color): Float {
    fun lin(c: Float): Float = if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    return 0.2126f * lin(color.red) + 0.7152f * lin(color.green) + 0.0722f * lin(color.blue)
}

/** WCAG contrast ratio between two opaque colours; always >= 1, and symmetric in its arguments. */
internal fun contrastRatio(
    a: Color,
    b: Color,
): Float {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
}

/**
 * [fill] unchanged when it already clears [minRatio] against [track]; otherwise lifted toward
 * [toward] (the seam's neutral end, `onSurface`) by the smallest fraction that does clear it, and
 * [toward] itself when even the full lift falls short. The lift is monotonic in contrast because
 * `onSurface` is far lighter than the dark track, so a bisection converges.
 */
internal fun seamFillForContrast(
    fill: Color,
    track: Color,
    toward: Color,
    minRatio: Float = SEAM_MIN_CONTRAST,
): Color {
    if (contrastRatio(fill, track) >= minRatio) return fill
    var lo = 0f
    var hi = 1f
    repeat(10) {
        val mid = (lo + hi) / 2f
        if (contrastRatio(lerp(fill, toward, mid), track) >= minRatio) hi = mid else lo = mid
    }
    return lerp(fill, toward, hi)
}

/**
 * Smallest alpha of a black veil over [cover] at which [ink] clears [minRatio] against the
 * veiled cover. 0f when the bare cover already clears it; capped at [maxAlpha]. Monotonic
 * (a black veil only darkens), so a bisection converges -- same shape as seamFillForContrast.
 */
internal fun scrimAlphaForContrast(
    cover: Color,
    ink: Color,
    minRatio: Float = 4.5f,
    maxAlpha: Float = 0.82f,
): Float {
    if (contrastRatio(ink, cover) >= minRatio) return 0f
    var lo = 0f
    var hi = 1f
    repeat(10) {
        val mid = (lo + hi) / 2f
        // lerp(cover, Black, mid) simulates a black veil with alpha 'mid' over an opaque 'cover'
        if (contrastRatio(ink, lerp(cover, Color.Black, mid)) >= minRatio) hi = mid else lo = mid
    }
    return hi.coerceAtMost(maxAlpha)
}
