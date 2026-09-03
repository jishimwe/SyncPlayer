package com.jpishimwe.syncplayer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.R

val provider: GoogleFont.Provider =
    GoogleFont.Provider(
        providerAuthority = "com.google.android.gms.font",
        providerPackage = "com.google.android.gms",
        certificates = R.array.com_google_android_gms_fonts_certs,
    )

@OptIn(ExperimentalTextApi::class)
val fontFamily: FontFamily =
    FontFamily(
        Font(
            R.font.nunito_sans,
            weight = FontWeight.Thin,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(100),
                ),
        ),
        Font(
            R.font.nunito_sans,
            weight = FontWeight.ExtraLight,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(200),
                ),
        ),
        Font(
            R.font.nunito_sans,
            weight = FontWeight.Light,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(300),
                ),
        ),
        Font(
            R.font.nunito_sans,
            weight = FontWeight.Normal,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(400),
                ),
        ),
        Font(
            R.font.nunito_sans,
            weight = FontWeight.Medium,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(500),
                ),
        ),
        Font(
            R.font.nunito_sans,
            weight = FontWeight.SemiBold,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(600),
                ),
        ),
        Font(
            R.font.nunito_sans,
            weight = FontWeight.Bold,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(700),
                ),
        ),
        Font(
            R.font.nunito_sans,
            weight = FontWeight.ExtraBold,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.weight(800),
                ),
        ),
    )

// Default Material 3 typography values
val baseline = Typography()

val AppTypography =
    Typography(
        displayLarge =
            baseline.displayLarge.copy(
                fontFamily = fontFamily,
                fontWeight = FontWeight.ExtraBold,
            ),
        displayMedium = baseline.displayMedium.copy(fontFamily = fontFamily),
        // ExtraLight, not ExtraBold: its only consumer (CustomTabRow's pivot label) has always
        // overridden the weight to ExtraLight, so the role's own definition never actually
        // rendered. Folded in here now that Wave 4 removed the role's other two consumers
        // (task 27d) -- no visual change, since the override was doing this already.
        displaySmall =
            baseline.displaySmall.copy(
                fontFamily = fontFamily,
                fontWeight = FontWeight.ExtraLight,
            ),
        headlineLarge =
            baseline.headlineLarge.copy(
                fontFamily = fontFamily,
                fontWeight = FontWeight.ExtraBold,
            ),
        headlineMedium = baseline.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = baseline.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge =
            baseline.titleLarge.copy(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
            ),
        titleMedium =
            baseline.titleMedium.copy(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
            ),
        titleSmall = baseline.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = baseline.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = baseline.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = baseline.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = baseline.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = baseline.labelMedium.copy(fontFamily = fontFamily),
        labelSmall =
            baseline.labelSmall.copy(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
            ),
    )

/**
 * Tabular monospace numerals for aligned numeric columns (play count, duration, sync
 * timestamps). Not yet wired to any call site.
 */
val MonoTabularNumerals: TextStyle =
    baseline.labelMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )

/**
 * The uppercase, tracked, monospace meta label -- one line of secondary facts under a title. Used
 * by the four seam headers, Now Playing, the mini player, the queue sheet, and the
 * library/playlists strips; it replaced five hand-rolled copies of this same recipe (VIS-11).
 *
 * The style uppercases nothing: every call site still transforms its own text with `.uppercase()`,
 * because a transform asked for in a `TextStyle` is not applied to the string the way the function
 * is. [size] is the only axis that varies between call sites; [weight] steps down only where a call
 * site animates it. `fontFeatureSettings = "tnum"` is inert on a monospace face (every figure
 * already shares an advance) but kept so the recipe is whole.
 */
fun metaLabel(
    size: TextUnit = 11.sp,
    weight: FontWeight = FontWeight.SemiBold,
): TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = weight,
        fontSize = size,
        letterSpacing = 0.13.em,
        fontFeatureSettings = "tnum",
    )

/** Now Playing / mini-player / queue-sheet register -- 10sp. */
val MetaLabelSmall: TextStyle = metaLabel(10.sp)

/** Album / Artist / Playlist seam-header register -- 11sp. */
val MetaLabelDefault: TextStyle = metaLabel()

/** Queue-sheet heading and History's counted switch -- 13sp. */
val MetaLabelLarge: TextStyle = metaLabel(13.sp)

/**
 * `bodySmall` at Light weight -- the recessive subtitle line on song, playlist and artist-catalog
 * rows. Named rather than folded into `bodySmall` itself: two other `bodySmall` call sites (the
 * playlist empty state, the song-picker sheet) keep the role's own weight.
 */
val bodySmallLight: TextStyle = AppTypography.bodySmall.copy(fontWeight = FontWeight.Light)
