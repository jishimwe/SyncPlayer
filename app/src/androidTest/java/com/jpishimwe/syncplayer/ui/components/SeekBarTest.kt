package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SeekBarTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val hasSetProgress = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

    private fun setContent(
        currentPosition: Long = 0L,
        duration: Long = 200_000L,
        onSeek: (Long) -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                SeekBar(
                    currentPosition = currentPosition,
                    duration = duration,
                    trackColor = Color.Gray,
                    progressColor = Color.White,
                    labelColor = Color.White,
                    onSeek = onSeek,
                    formatTime = ::formatDuration,
                )
            }
        }
    }

    @Test
    fun exposesProgressRangeInfo() {
        setContent()
        composeTestRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .assertIsDisplayed()
    }

    @Test
    fun exposesSetProgressAction() {
        setContent()
        composeTestRule.onNode(hasSetProgress).assertIsDisplayed()
    }

    @Test
    fun setProgressAction_seeksToMatchingPosition() {
        var seekedTo: Long? = null
        setContent(duration = 200_000L, onSeek = { seekedTo = it })

        val node = composeTestRule.onNode(hasSetProgress)
        node.performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
            setProgress(0.5f)
        }

        assertEquals(100_000L, seekedTo)
    }

    @Test
    fun touchStripIsAtLeast48dp() {
        setContent()

        val bounds = composeTestRule.onNode(hasSetProgress).getUnclippedBoundsInRoot()

        assertTrue("height was ${bounds.height}", bounds.height >= 48.dp)
    }
}
