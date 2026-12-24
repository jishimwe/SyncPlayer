package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.util.formatDuration

/**
 * The one figure a list row carries, picked by the caller from the list's context (list-row plan
 * §2). A list picks one kind for every row -- a list whose rows switch between one and two
 * figures reads as broken -- so the collapse is per list or section, never per row.
 */
sealed interface RowFigure {
    /** The default: `m:ss`. */
    data class Duration(
        val millis: Long,
    ) : RowFigure

    /** `4×`, for a list sorted by play count. */
    data class Plays(
        val count: Int,
    ) : RowFigure

    /** An album's year; blank when [year] is 0 (untagged). */
    data class Year(
        val year: Int,
    ) : RowFigure
}

/** The figure column's minimum width: enough for `59:59` at the default font scale. */
private val FigureMinWidth = 44.dp

private val FigureStyle =
    MonoTabularNumerals.copy(fontSize = 12.sp, letterSpacing = 0.sp)

/**
 * Right-aligned in a column that only widens for a figure that would not fit (a large font scale,
 * or an hour-long duration), so figures end on one edge down the list without measuring.
 */
@Composable
fun RowFigureText(
    figure: RowFigure,
    modifier: Modifier = Modifier,
) {
    val plays = figure as? RowFigure.Plays
    val playsDesc = plays?.let { stringResource(R.string.cd_play_count, it.count) }
    val text =
        when (figure) {
            is RowFigure.Duration -> formatDuration(figure.millis)
            is RowFigure.Plays -> stringResource(R.string.row_figure_plays, figure.count)
            is RowFigure.Year -> if (figure.year > 0) figure.year.toString() else ""
        }
    Text(
        text = text,
        maxLines = 1,
        style = FigureStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        modifier =
            modifier
                .widthIn(min = FigureMinWidth)
                .then(
                    if (playsDesc !=
                        null
                    ) {
                        Modifier.semantics { contentDescription = playsDesc }
                    } else {
                        Modifier
                    },
                ),
    )
}
