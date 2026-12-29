package com.jpishimwe.syncplayer.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.MotionTokens

/**
 * Drives the Now Playing bottom sheet.
 *
 * progress = 0f → only the mini-player strip is visible (panel translated off-screen below)
 * progress = 1f → full-screen expanded player
 *
 * All drag, fling, and anchor-snap logic lives here.
 * Derived visual values (translateY, cornerRadius, alphas) are computed from [progress].
 *
 * [onDragDelta] and [onDragEnd] are suspend functions — call them directly from a gesture
 * coroutine (awaitEachGesture) to avoid launching concurrent coroutines that could race with
 * animateTo and leave the sheet frozen mid-travel.
 */
class PlayerSheetState(
    screenHeightPx: Float,
    miniPeekPx: Float,
    initialProgress: Float = 0f,
) {
    private val screenHeightPxState = mutableFloatStateOf(screenHeightPx)
    private val miniPeekPxState = mutableFloatStateOf(miniPeekPx)

    var screenHeightPx: Float
        get() = screenHeightPxState.value
        private set(value) {
            screenHeightPxState.value = value
        }

    var miniPeekPx: Float
        get() = miniPeekPxState.value
        private set(value) {
            miniPeekPxState.value = value
        }

    val progress = Animatable(initialProgress)

    // ── Derived layout values ────────────────────────────────────────────

    /** TranslateY to apply to the sheet panel via Modifier.offset. */
    val translateY: Float
        get() = (screenHeightPx - miniPeekPx) * (1f - progress.value)

    /** Corner radius — morphs from pill (16dp) to full-screen (0dp). */
    val cornerRadius: Dp
        get() = (16f * (1f - progress.value)).coerceAtLeast(0f).dp

    /** Alpha for the mini-player content layer (fades out as sheet opens). */
    val miniAlpha: Float
        get() = (1f - progress.value * 3f).coerceIn(0f, 1f)

    /** Alpha for the full player content layer (fades in as sheet opens). */
    val playerAlpha: Float
        get() = ((progress.value - 0.2f) / 0.8f).coerceIn(0f, 1f)

    /**
     * True when the sheet is more than halfway open.
     * Used to flip the status bar appearance and enable full-player gestures.
     */
    val isExpanded: Boolean
        get() = progress.value > 0.5f

    // ── Dimension updates (for rotation/resize) ──────────────────────────

    /**
     * Updates the screen height and peek height. Called by rememberPlayerSheetState
     * via SideEffect when dimensions change on rotation/resize.
     * The progress fraction is maintained across the dimension change.
     */
    fun updateDimensions(
        screenHeightPx: Float,
        miniPeekPx: Float,
    ) {
        this.screenHeightPx = screenHeightPx
        this.miniPeekPx = miniPeekPx
    }

    // ── Drag handling ────────────────────────────────────────────────────

    /**
     * Called on every drag delta from the gesture coroutine or the nested scroll connection.
     * [deltaY] is positive when dragging downward (collapsing direction).
     */
    suspend fun onDragDelta(deltaY: Float) {
        val progressDelta = -deltaY / (screenHeightPx - miniPeekPx)
        val newProgress = (progress.value + progressDelta).coerceIn(0f, 1f)
        progress.snapTo(newProgress)
    }

    /**
     * Called when the drag gesture ends.
     * A strong fling (above [velocityThresholdPxPerSec]) wins over position;
     * otherwise the sheet snaps to whichever anchor [progress] is closest to.
     *
     * [velocityY] is in px/s, positive = downward (collapsing direction).
     */
    suspend fun onDragEnd(
        velocityY: Float,
        velocityThresholdPxPerSec: Float = 800f,
    ) {
        val targetAnchor =
            when {
                velocityY < -velocityThresholdPxPerSec -> 1f // strong upward fling → expand
                velocityY > velocityThresholdPxPerSec -> 0f // strong downward fling → collapse
                progress.value >= 0.5f -> 1f // position-based
                else -> 0f
            }
        val spec =
            if (targetAnchor == 1f) {
                MotionTokens.SheetExpandSpring
            } else {
                MotionTokens.SheetCollapseSpring
            }
        progress.animateTo(targetAnchor, spec)
    }

    // ── Programmatic expand / collapse ───────────────────────────────────

    suspend fun expand() {
        progress.animateTo(1f, MotionTokens.SheetExpandSpring)
    }

    suspend fun collapse() {
        progress.animateTo(0f, MotionTokens.SheetCollapseSpring)
    }
}

internal fun playerSheetStateSaver(
    screenHeightPx: Float,
    miniPeekPx: Float,
): Saver<PlayerSheetState, Boolean> =
    Saver(
        save = { it.isExpanded },
        restore = { wasExpanded ->
            PlayerSheetState(
                screenHeightPx = screenHeightPx,
                miniPeekPx = miniPeekPx,
                initialProgress = if (wasExpanded) 1f else 0f,
            )
        },
    )

@Composable
fun rememberPlayerSheetState(
    screenHeightPx: Float,
    miniPeekPx: Float,
): PlayerSheetState {
    val state =
        rememberSaveable(saver = playerSheetStateSaver(screenHeightPx, miniPeekPx)) {
            PlayerSheetState(screenHeightPx = screenHeightPx, miniPeekPx = miniPeekPx)
        }
    SideEffect {
        state.updateDimensions(screenHeightPx, miniPeekPx)
    }
    return state
}
