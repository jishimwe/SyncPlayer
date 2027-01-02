package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.Spacing

/**
 * A small modal panel in the queue sheet's square geometry, painted from the theme. It opens fully
 * -- half height would leave the end of its content below the screen edge (#171) -- and scrolls,
 * so everything in it stays reachable in landscape and at a large font scale.
 *
 * Content that scrolls itself, such as a lazy list, passes [scrollable] = false.
 *
 * It is its own window. Opened over the queue sheet it sits above it, and back, a scrim tap or a
 * swipe down closes this one only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SquareModalSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        shape = RectangleShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { SheetGrabber(MaterialTheme.colorScheme.onSurfaceVariant) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier =
                if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier,
            content = content,
        )
    }
}

/** A hard 32x3dp block, not the Material pill -- square is the default. */
@Composable
internal fun SheetGrabber(color: Color) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(width = 32.dp, height = 3.dp).background(color))
    }
}
