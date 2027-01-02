package com.jpishimwe.syncplayer.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * The row's covers always fill the square, whatever their number and whatever fails to load. Read
 * from pixels: one-colour covers and addresses that lead nowhere, over a green box that shows
 * through wherever there is a hole.
 */
class PlaylistCollageCoversTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun oneCover_fillsTheSquare() {
        setCollage(cover(Color.Red))
        waitForCovers(listOf(Color.Red))
    }

    @Test
    fun twoCovers_fillTheSquare() {
        setCollage(cover(Color.Red), cover(Color.Blue))
        waitForCovers(listOf(Color.Red, Color.Blue))
    }

    @Test
    fun threeCovers_fillTheSquare() {
        setCollage(cover(Color.Red), cover(Color.Blue), cover(Color.Yellow))
        waitForCovers(listOf(Color.Red, Color.Blue, Color.Yellow))
    }

    @Test
    fun fourCovers_fillTheSquare() {
        setCollage(cover(Color.Red), cover(Color.Blue), cover(Color.Yellow), cover(Color.Magenta))
        waitForCovers(listOf(Color.Red, Color.Blue, Color.Yellow, Color.Magenta))
    }

    @Test
    fun fourCovers_oneBroken_theOtherThreeFillTheSquare() {
        setCollage(cover(Color.Red), BROKEN_1, cover(Color.Blue), cover(Color.Yellow))
        waitForCovers(listOf(Color.Red, Color.Blue, Color.Yellow))
    }

    @Test
    fun twoCovers_oneBroken_theOtherFillsTheSquare() {
        setCollage(BROKEN_1, cover(Color.Red))
        waitForCovers(listOf(Color.Red))
    }

    @Test
    fun allCoversBroken_showTheNote() {
        setCollage(BROKEN_1, BROKEN_2)
        waitFor { it.isNote() }
    }

    @Test
    fun noCovers_showTheNote() {
        setCollage()
        waitFor { it.isNote() }
    }

    private fun setCollage(vararg covers: String) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                Box(
                    Modifier
                        .testTag(TAG)
                        .size(ListRowDefaults.LeadingSize)
                        .background(BEHIND),
                ) {
                    PlaylistCollage(artUris = covers.toList(), modifier = Modifier.fillMaxSize())
                }
            }
        }
    }

    /** Every one of [expected] is drawn, and nothing else shows, not even a line between covers. */
    private fun waitForCovers(expected: List<Color>) =
        waitFor { pixels ->
            val seen = pixels.all()
            expected.all { color -> seen.any { it.isCloseTo(color) } } &&
                seen.all { pixel -> expected.any { pixel.isCloseTo(it) } }
        }

    private fun waitFor(condition: (PixelMap) -> Boolean) =
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            condition(composeTestRule.onNodeWithTag(TAG).captureToImage().toPixelMap())
        }

    /** The background in the corners, and something drawn over it in between. */
    private fun PixelMap.isNote() =
        this[0, 0].isCloseTo(BEHIND) && all().any { !it.isCloseTo(BEHIND) }

    private fun PixelMap.all(): List<Color> =
        (0 until height).flatMap { y -> (0 until width).map { x -> this[x, y] } }

    private fun Color.isCloseTo(other: Color) =
        abs(red - other.red) < 0.03f &&
            abs(green - other.green) < 0.03f &&
            abs(blue - other.blue) < 0.03f

    /** A small one-colour picture in the app's cache, as an address Coil can load. */
    private fun cover(color: Color): String {
        val file = File(composeTestRule.activity.cacheDir, "test_cover_${color.toArgb()}.png")
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color.toArgb())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file).toString()
    }

    private companion object {
        const val TAG = "collage"
        const val BROKEN_1 = "content://missing/1"
        const val BROKEN_2 = "content://missing/2"
        val BEHIND = Color.Green
    }
}
