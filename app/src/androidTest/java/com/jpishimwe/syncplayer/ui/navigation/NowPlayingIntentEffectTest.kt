package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.jpishimwe.syncplayer.ui.player.PlayerSheetState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.selection.SelectionModeHost
import com.jpishimwe.syncplayer.ui.shared.previewSongBlindingLights
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NowPlayingIntentEffectTest {
    @get:Rule
    val rule = createComposeRule()

    private var signal by mutableIntStateOf(0)
    private var state by mutableStateOf(PlayerUiState())
    private val sheet = PlayerSheetState(screenHeightPx = 2000f, miniPeekPx = 200f)
    private val selectionMode = SelectionModeHost()

    private fun host() {
        rule.setContent {
            NowPlayingIntentEffect(signal, state, sheet, selectionMode, onBeforeExpand = {})
        }
    }

    private val ready get() =
        PlayerUiState(
            currentSong = previewSongBlindingLights,
            isSessionReady = true,
        )

    @Test
    fun waitsForTheSongThenOpens() {
        host()
        signal = 1
        rule.waitForIdle()
        assertEquals(0f, sheet.progress.value)

        state = ready
        rule.waitForIdle()
        assertEquals(1f, sheet.progress.value)
    }

    @Test
    fun dropsTheRequestWhenThereIsNothingToShow() {
        host()
        signal = 1
        state = PlayerUiState(isSessionReady = true)
        rule.waitForIdle()

        state = ready
        rule.waitForIdle()
        assertEquals(0f, sheet.progress.value)
    }

    @Test
    fun endsSelectModeBeforeOpening() {
        var exits = 0
        selectionMode.onExitRequest = { exits++ }
        state = ready
        host()

        signal = 1
        rule.waitForIdle()
        assertEquals(1, exits)
        assertEquals(1f, sheet.progress.value)
    }
}
