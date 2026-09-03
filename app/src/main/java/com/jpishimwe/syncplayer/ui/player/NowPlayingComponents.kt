package com.jpishimwe.syncplayer.ui.player

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Spacing
import java.util.Locale

/**
 * The uppercase tracked mono label, the same one Album detail's seam header sets. Both halves
 * matter: the style does not uppercase anything, so every call site transforms its own text.
 */
internal val NowPlayingMetaLabel: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 0.13.em,
        fontFeatureSettings = "tnum",
    )

private val ArtistSize = 17.sp
private val TitleToArtistGap: Dp = 10.dp
private val ArtistToMetaGap: Dp = 4.dp

val NowPlayingUpNextHeight: Dp = 64.dp

/**
 * Title, artist, and one mono meta line -- all on the 16dp spine, all on the flat panel.
 *
 * The title is set in the pivot header's own role (`displaySmall`, 36sp at weight 200) and
 * lowercased, exactly as Album, Artist and Playlist detail set their names. It is one line and it
 * is allowed to run off the right edge rather than ellipsing into a narrower column: the three
 * translucent `tertiaryContainer` pills this replaces were the last rounded, translucent things
 * left on the screen.
 */
@Composable
fun NowPlayingTrackInfo(
    song: Song?,
    skin: NowPlayingSkin,
    modifier: Modifier = Modifier,
) {
    val locale = Locale.getDefault()
    val meta =
        buildList {
            song?.album?.takeIf { it.isNotBlank() }?.let { add(it) }
            song?.year?.takeIf { it > 0 }?.let { add(it.toString()) }
        }.joinToString(" · ").uppercase(locale)
    val plays = song?.playCount ?: 0
    val playLabel =
        if (plays > 0) {
            pluralStringResource(R.plurals.np_play_count, plays, plays)
        } else {
            stringResource(R.string.np_never_played)
        }

    Column(modifier = modifier.fillMaxWidth().clipToBounds()) {
        Text(
            text = song?.title?.lowercase(locale).orEmpty(),
            style = MaterialTheme.typography.displaySmall,
            color = skin.title,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.padding(start = Spacing.lg),
        )
        Spacer(Modifier.height(TitleToArtistGap))
        Text(
            text = song?.artist.orEmpty(),
            style =
                MaterialTheme.typography.bodyLarge.copy(
                    fontSize = ArtistSize,
                    fontWeight = FontWeight.Light,
                ),
            color = skin.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )
        Spacer(Modifier.height(ArtistToMetaGap))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = meta,
                style = NowPlayingMetaLabel,
                color = skin.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(Spacing.md))
            Text(
                text = playLabel,
                style = MonoTabularNumerals,
                color = if (plays > 0) skin.muted else skin.dim,
                maxLines = 1,
            )
        }
    }
}

/**
 * One static row naming what plays next, and opening the queue when tapped.
 *
 * Without it the queue is reachable only by a swipe up that nothing on the screen advertises, and
 * the panel's lower third is dead space. It is deliberately not a list: a second scrolling surface
 * inside a sheet that is itself dragged to dismiss is a gesture collision this screen does not
 * need.
 */
@Composable
fun NowPlayingUpNextStrip(
    upNextCount: Int,
    nextTitle: String,
    skin: NowPlayingSkin,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(NowPlayingUpNextHeight)
                .background(skin.strip)
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.mini_player_up_next, upNextCount),
                style = NowPlayingMetaLabel,
                color = skin.muted,
                maxLines = 1,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = nextTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = skin.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Spacing.md))
        Icon(
            imageVector = Icons.Default.KeyboardArrowUp,
            // The row's own label and title already say what this is, and the top bar's queue
            // block already owns the "Queue" description -- a second one here would give
            // TalkBack, and onNodeWithContentDescription, two matches for one action.
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = skin.muted,
        )
    }
}

/**
 * The playing state in words, and in weight -- two of the four codings, alongside the play block's
 * glyph and its tone.
 *
 * The weight is not decoration. Word and glyph both vanish for anyone reading the screen at arm's
 * length; a bold line against a regular one is the coding that survives that, and it is the one the
 * transport row's own KDoc has always claimed without the label actually carrying it.
 *
 * When [playbackError] is non-null it takes this line over entirely: a greyed-out transport with
 * the track title still showing is not an explanation, so the label -- which already owns the "say
 * the state in words" job -- says the failure in words instead, in the error colour and in a
 * readable size rather than the mono state token.
 */
@Composable
fun NowPlayingStateLabel(
    isPlaying: Boolean,
    skin: NowPlayingSkin,
    playbackError: PlaybackError? = null,
    modifier: Modifier = Modifier,
) {
    if (playbackError != null) {
        Text(
            text = stringResource(playbackError.messageRes()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = modifier.padding(horizontal = Spacing.lg),
        )
        return
    }
    Text(
        text =
            stringResource(
                if (isPlaying) R.string.np_state_playing else R.string.np_state_paused,
            ),
        style =
            NowPlayingMetaLabel.copy(
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
            ),
        color = skin.muted,
        maxLines = 1,
        modifier = modifier.padding(start = Spacing.lg),
    )
}

@StringRes
internal fun PlaybackError.messageRes(): Int =
    when (this) {
        PlaybackError.FILE_NOT_FOUND -> R.string.np_error_file_not_found
        PlaybackError.NO_PERMISSION -> R.string.np_error_no_permission
        PlaybackError.UNSUPPORTED_FORMAT -> R.string.np_error_unsupported_format
        PlaybackError.NETWORK -> R.string.np_error_network
        PlaybackError.UNKNOWN -> R.string.np_error_unknown
    }

/** The song after the current one, if the queue has one. */
internal fun nextSongTitle(
    queue: List<QueueItem>,
    currentIndex: Int,
): String? = queue.getOrNull(currentIndex + 1)?.song?.title
