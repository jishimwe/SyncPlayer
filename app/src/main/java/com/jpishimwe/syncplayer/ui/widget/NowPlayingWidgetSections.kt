package com.jpishimwe.syncplayer.ui.widget

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.FixedColorProvider
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.BrandAccent

// Sub-composables for NowPlayingWidget.kt (issue #37 split): the compact and expanded layouts,
// the media controls row, and the album art.

/** Accent color matching the app theme, derived from BrandAccent */
private val AccentColor = BrandAccent.toArgb()
private val TextPrimary = "#FFFFFFFF".toColorInt()
private val TextSecondary = "#B3FFFFFF".toColorInt()

// Shared with NowPlayingWidgetUpdater, which pre-decodes art at these exact sizes off the main
// thread before composition runs -- the composable's cache lookup only hits if the key matches.
internal val CompactArtSize = 56.dp
internal val ExpandedArtSize = 80.dp

// ── Compact (4×1): album art | title + subtitle | controls ──────────────────

@SuppressLint("RestrictedApi")
@Composable
internal fun CompactContent(
    context: Context,
    title: String?,
    subtitle: String?,
    albumArtUri: String?,
    isPlaying: Boolean,
    hasContent: Boolean,
) {
    Row(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Album art
        AlbumArt(context, albumArtUri, size = CompactArtSize)

        Spacer(modifier = GlanceModifier.width(12.dp))

        // Song info
        Column(
            modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Title in accent color (like the reference)
            Text(
                text = title ?: context.getString(R.string.widget_not_playing),
                style =
                    TextStyle(
                        color =
                            FixedColorProvider(
                                if (hasContent) {
                                    Color(AccentColor)
                                } else {
                                    Color(TextPrimary)
                                },
                            ),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    ),
                maxLines = 1,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style =
                        TextStyle(
                            color =
                                FixedColorProvider(
                                    Color(TextPrimary),
                                ),
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                        ),
                    maxLines = 1,
                )
            }
        }

        // Controls
        if (hasContent) {
            MediaControls(isPlaying = isPlaying)
        }
    }
}

// ── Expanded (4×2): album art + info on top, controls below ─────────────────

@SuppressLint("RestrictedApi")
@Composable
internal fun ExpandedContent(
    context: Context,
    title: String?,
    subtitle: String?,
    albumArtUri: String?,
    isPlaying: Boolean,
    hasContent: Boolean,
) {
    Column(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .padding(12.dp),
    ) {
        // Top: album art + song info
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArt(context, albumArtUri, size = ExpandedArtSize)

            Spacer(modifier = GlanceModifier.width(12.dp))

            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title ?: context.getString(R.string.widget_not_playing),
                    style =
                        TextStyle(
                            color =
                                FixedColorProvider(
                                    if (hasContent) {
                                        Color(AccentColor)
                                    } else {
                                        Color(TextPrimary)
                                    },
                                ),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        ),
                    maxLines = 1,
                )
                if (subtitle != null) {
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style =
                            TextStyle(
                                color =
                                    FixedColorProvider(
                                        Color(TextPrimary),
                                    ),
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                            ),
                        maxLines = 1,
                    )
                }
            }
        }

        // Bottom: controls centered
        if (hasContent) {
            Spacer(modifier = GlanceModifier.height(8.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MediaControls(isPlaying = isPlaying)
            }
        }
    }
}

// ── Media controls row ──────────────────────────────────────────────────────

@Composable
private fun MediaControls(
    isPlaying: Boolean,
    context: Context = androidx.glance.LocalContext.current,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Previous — subtle background
        ControlButton(
            iconRes = R.drawable.ic_widget_skip_previous,
            contentDescription = context.getString(R.string.cd_skip_previous),
            btnSize = 48.dp,
            iconSize = 22.dp,
            action = actionRunCallback<SkipPreviousCallback>(),
            backgroundRes = R.drawable.widget_control_bg,
            tintColor = Color(TextPrimary),
        )

        Spacer(modifier = GlanceModifier.width(6.dp))

        // Play/Pause — accent background, larger
        ControlButton(
            iconRes =
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            contentDescription =
                if (isPlaying) {
                    context.getString(R.string.cd_pause)
                } else {
                    context.getString(R.string.cd_play)
                },
            btnSize = 52.dp,
            iconSize = 28.dp,
            action = actionRunCallback<PlayPauseCallback>(),
            backgroundRes = R.drawable.widget_play_btn_bg,
            tintColor = Color(AccentColor),
        )

        Spacer(modifier = GlanceModifier.width(6.dp))

        // Next — subtle background
        ControlButton(
            iconRes = R.drawable.ic_widget_skip_next,
            contentDescription = context.getString(R.string.cd_skip_next),
            btnSize = 48.dp,
            iconSize = 22.dp,
            action = actionRunCallback<SkipNextCallback>(),
            backgroundRes = R.drawable.widget_control_bg,
            tintColor = Color(TextPrimary),
        )
    }
}

@SuppressLint("RestrictedApi")
@Composable
private fun ControlButton(
    iconRes: Int,
    contentDescription: String,
    btnSize: Dp,
    iconSize: Dp,
    action: Action,
    backgroundRes: Int,
    tintColor: Color,
) {
    Box(
        modifier =
            GlanceModifier
                .size(btnSize)
                .background(ImageProvider(backgroundRes))
                .clickable(action, rippleOverride = 0),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = contentDescription,
            modifier = GlanceModifier.size(iconSize),
            colorFilter =
                ColorFilter.tint(
                    FixedColorProvider(
                        tintColor,
                    ),
                ),
        )
    }
}

// ── Album art ───────────────────────────────────────────────────────────────

@SuppressLint("RestrictedApi")
@Composable
private fun AlbumArt(
    context: Context,
    albumArtUri: String?,
    size: Dp,
) {
    // Decoding is downsampled and cached by NowPlayingWidgetUpdater / WidgetArtCache (#128 / A9) --
    // this lookup is normally a cache hit rather than a fresh full-resolution decode.
    val bitmap =
        albumArtUri?.let {
            WidgetArtCache.getOrDecode(context, it, widgetArtTargetPx(context, size))
        }
    Box(
        modifier =
            GlanceModifier
                .size(size)
                .background(ImageProvider(R.drawable.widget_album_art_clip)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                provider = ImageProvider(bitmap),
                contentDescription = context.getString(R.string.cd_album_art),
                modifier = GlanceModifier.fillMaxSize().cornerRadius(8.dp),
                contentScale = ContentScale.Crop,
            )
        } else {
            Image(
                provider = ImageProvider(R.drawable.album_default_foreground),
                contentDescription = context.getString(R.string.cd_no_album_art),
                modifier = GlanceModifier.size(32.dp),
                colorFilter =
                    ColorFilter.tint(
                        FixedColorProvider(
                            Color(TextSecondary),
                        ),
                    ),
            )
        }
    }
}
