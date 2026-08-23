package com.jpishimwe.syncplayer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Spacing scale used across the library restyle. Not yet wired to call sites. */
@Immutable
object Spacing {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp
}

/** Icon size scale used across the library restyle. Not yet wired to call sites. */
@Immutable
object IconSize {
    val sm: Dp = 20.dp
    val md: Dp = 24.dp
    val lg: Dp = 32.dp
    val xl: Dp = 40.dp
}

/** Shape scale used across the library restyle. Not yet wired to call sites. */
@Immutable
object AppShapes {
    val none: Shape = RectangleShape
    val subtle: Shape = RoundedCornerShape(4.dp)
    val pill: Shape = RoundedCornerShape(percent = 50)
}

/**
 * Opacity scale used across the library restyle.
 * [inactivePivot] is the one round value that clears 3:1 contrast in both themes — dark 4.38:1,
 * light 3.27:1 (light is the binding constraint). See the plan's task 9e for the computation.
 * Shared by the pivot header (task 9) and the Wave 2 letter headers, which use the same rule.
 */
@Immutable
object Opacity {
    val inactivePivot: Float = 0.50f
}
