package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

/**
 * The three colours select mode's chrome paints with. Defaults to the theme; the queue sheet, which
 * paints from the cover-sampled skin rather than the theme, passes its own (plan section 8).
 */
data class SelectionColors(
    val container: Color,
    val content: Color,
    val muted: Color,
)

@Composable
fun selectionColors(): SelectionColors =
    SelectionColors(
        container = MaterialTheme.colorScheme.surface,
        content = MaterialTheme.colorScheme.onSurface,
        muted = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/**
 * The top bar of select mode (list-row plan section 7): `× · N selected · Select all`. It replaces
 * the screen's own chrome, so it claims the status-bar inset itself and paints an opaque ground.
 */
@Composable
fun SelectionHeader(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
    colors: SelectionColors = selectionColors(),
    // False inside a sheet, which already sits below the status bar.
    insetStatusBar: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.container)
                .then(if (insetStatusBar) Modifier.statusBarsPadding() else Modifier)
                .height(TouchTarget + Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .padding(start = Spacing.xs)
                    .size(TouchTarget)
                    .clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.cd_cancel_selection),
                tint = colors.content,
                modifier = Modifier.size(IconSize.md),
            )
        }
        Text(
            text = pluralStringResource(R.plurals.selection_count, count, count),
            style = MaterialTheme.typography.titleMedium,
            color = colors.content,
            modifier = Modifier.weight(1f).padding(horizontal = Spacing.md),
        )
        TextButton(
            onClick = onSelectAll,
            colors = ButtonDefaults.textButtonColors(contentColor = colors.content),
            modifier = Modifier.padding(end = Spacing.sm),
        ) {
            Text(stringResource(R.string.selection_select_all))
        }
    }
}

/** One verb on the [SelectionActionBar]. */
data class SelectionAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
)

/**
 * The bottom bar of select mode: labelled icons at thumb reach, in the mini player's place. The
 * caller decides where it sits -- the bottom of the screen, or pinned to the queue sheet's foot.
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
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(containerColor)
                .then(if (insetNavigationBar) Modifier.navigationBarsPadding() else Modifier),
    ) {
        actions.forEach { action ->
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(SelectionBarHeight)
                        .clickable(role = Role.Button, onClick = action.onClick),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = null,
                    tint = colors.content,
                    modifier = Modifier.size(IconSize.md),
                )
                Text(
                    text = action.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The bar height above the navigation inset -- what a snackbar or a list must clear. */
val SelectionBarHeight = 72.dp

/**
 * The checkbox that replaces a row's ⋮ (and drag handle) in select mode. Filled in `onSurface`,
 * not the accent: the accent marks one thing in a set -- the playing row -- and a selection is
 * many (plan section 4). Display only; the row's own tap toggles it.
 */
@Composable
fun SelectionCheckbox(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.size(TouchTarget), contentAlignment = Alignment.Center) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors =
                CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.onSurface,
                    checkmarkColor = MaterialTheme.colorScheme.surface,
                    uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    disabledCheckedColor = Color.Unspecified,
                ),
        )
    }
}

/** The faint lighter ground of a ticked row. */
@Composable
fun selectedRowGround(): Color =
    MaterialTheme.colorScheme.onSurface.copy(alpha = SELECTED_GROUND_ALPHA)

private const val SELECTED_GROUND_ALPHA = 0.08f
