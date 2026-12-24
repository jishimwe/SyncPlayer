package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

/**
 * One verb on the [SelectionActionBar]. When the bar is too narrow for all of them, the lowest
 * [priority] moves behind More first; see [SelectionPriority].
 */
data class SelectionAction(
    val icon: ImageVector,
    val label: String,
    val priority: Int,
    val onClick: () -> Unit,
)

/**
 * Which verbs give up their place first on a narrow bar (#215). Queueing goes first: Play covers
 * the common case, and both queue verbs are also in every row's own menu.
 */
object SelectionPriority {
    const val ADD_TO_QUEUE = 0
    const val PLAY_NEXT = 1
    const val ADD_TO_PLAYLIST = 2
    const val REMOVE = 3
    const val RATE = 4
    const val PLAY = 5
}

/**
 * The actions that keep a slot of at least [minSlotWidth] on a bar [barWidth] wide, and those that
 * move behind More. More takes a slot itself, so it never hides just one verb. Both lists keep the
 * order of [actions].
 */
internal fun splitForWidth(
    actions: List<SelectionAction>,
    barWidth: Int,
    minSlotWidth: Int,
): Pair<List<SelectionAction>, List<SelectionAction>> {
    val slots = (barWidth / minSlotWidth.coerceAtLeast(1)).coerceAtLeast(2)
    if (actions.size <= slots) return actions to emptyList()
    val kept = actions.sortedByDescending { it.priority }.take(slots - 1).toSet()
    return actions.partition { it in kept }
}

/**
 * The bottom bar of select mode: labelled icons at thumb reach, in the mini player's place. The
 * caller decides where it sits -- the bottom of the screen, or pinned to the queue sheet's foot.
 *
 * An action fits when its longest word does: labels take two lines before a verb has to move
 * behind More. All labels then reserve the same lines, so the icons stay on one level.
 */
@Composable
fun SelectionActionBar(
    actions: List<SelectionAction>,
    modifier: Modifier = Modifier,
    colors: SelectionColors = selectionColors(),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    // False inside a sheet, which pins the bar to its own foot.
    insetNavigationBar: Boolean = true,
) {
    val moreLabel = stringResource(R.string.selection_action_more)
    val labelStyle = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    fun widthOf(text: String): Int = measurer.measure(text, labelStyle).size.width

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .background(containerColor)
                .then(if (insetNavigationBar) Modifier.navigationBarsPadding() else Modifier),
    ) {
        val slotPadding = with(density) { (LabelPadding * 2).roundToPx() }
        val longestWord =
            (actions.map { it.label } + moreLabel).flatMap { it.split(' ') }.maxOf(::widthOf)
        val minSlot = maxOf(longestWord + slotPadding, with(density) { TouchTarget.roundToPx() })
        val (shown, hidden) = splitForWidth(actions, constraints.maxWidth, minSlot)
        val slotCount = shown.size + if (hidden.isEmpty()) 0 else 1
        val labelWidth = constraints.maxWidth / slotCount - slotPadding
        val lines = if (shown.any { widthOf(it.label) > labelWidth }) 2 else 1

        Row {
            shown.forEach { action ->
                SelectionBarItem(
                    icon = action.icon,
                    label = action.label,
                    lines = lines,
                    colors = colors,
                    onClick = action.onClick,
                    modifier = Modifier.weight(1f),
                )
            }
            if (hidden.isNotEmpty()) {
                Box(modifier = Modifier.weight(1f)) {
                    var expanded by remember { mutableStateOf(false) }
                    SelectionBarItem(
                        icon = Icons.Default.MoreVert,
                        label = moreLabel,
                        lines = lines,
                        colors = colors,
                        onClick = { expanded = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        hidden.forEach { action ->
                            DropdownMenuItem(
                                text = { Text(action.label) },
                                leadingIcon = { Icon(action.icon, contentDescription = null) },
                                onClick = {
                                    expanded = false
                                    action.onClick()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionBarItem(
    icon: ImageVector,
    label: String,
    lines: Int,
    colors: SelectionColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .height(selectionBarHeight())
                .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.content,
            modifier = Modifier.size(IconSize.md),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
            textAlign = TextAlign.Center,
            minLines = lines,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = LabelPadding),
        )
    }
}

private val LabelPadding = Spacing.xs

private val SelectionBarMinHeight = 72.dp

/**
 * The bar height above the navigation inset -- what a snackbar or a list must clear. 72dp until
 * the font scale makes an icon over two label lines taller than that.
 */
@Composable
fun selectionBarHeight(): Dp {
    val labelLine = MaterialTheme.typography.labelSmall.lineHeight
    val content = with(LocalDensity.current) { IconSize.md + labelLine.toDp() * 2 + Spacing.sm }
    return maxOf(SelectionBarMinHeight, content)
}
