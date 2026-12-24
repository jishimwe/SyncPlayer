package com.jpishimwe.syncplayer.ui.playlists

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.model.Song
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * What the playlist hero paints when some covers do not load (#216). The ground is cleared from the
 * semantics tree, so these read pixels: real one-colour covers next to addresses that lead nowhere,
 * over a green box that shows through wherever nothing was drawn.
 */
class PlaylistDetailGroundTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var nameField = Color.Unspecified

    @Test
    fun twoCovers_firstBroken_theOtherFillsTheHero() {
        setGround(BROKEN_1, cover(Color.Red))
        waitForPixels(LEFT to Color.Red, RIGHT_TOP to Color.Red, RIGHT_BOTTOM to Color.Red)
    }

    @Test
    fun threeCovers_firstBroken_theOtherTwoFillTheHero() {
        setGround(BROKEN_1, cover(Color.Red), cover(Color.Blue))
        waitForPixels(LEFT to Color.Red, RIGHT_TOP to Color.Blue, RIGHT_BOTTOM to Color.Blue)
    }

    @Test
    fun allCoversBroken_theNameFieldFillsTheHero() {
        setGround(BROKEN_1, BROKEN_2, BROKEN_3)
        composeTestRule.waitForIdle()
        waitForPixels(LEFT to nameField, RIGHT_BOTTOM to nameField)
    }

    @Test
    fun fourCovers_firstBroken_keepTheFourCells() {
        setGround(BROKEN_1, cover(Color.Red), cover(Color.Blue), cover(Color.Yellow))
        val fourCells =
            arrayOf(
                LEFT to BEHIND,
                RIGHT_TOP to Color.Red,
                RIGHT_BOTTOM to Color.Blue,
                BOTTOM to Color.Yellow,
            )
        waitForPixels(*fourCells)
        composeTestRule.waitForIdle()
        assertTrue(pixelsMatch(fourCells))
    }

    private fun setGround(vararg covers: String) {
        composeTestRule.setContent {
            nameField = MaterialTheme.colorScheme.surfaceVariant
            Box(Modifier.testTag(TAG).background(BEHIND)) {
                PlaylistDetailGround(
                    playlistId = 1L,
                    playlistName = "Road Trip",
                    playlistSongs = covers.mapIndexed { i, uri -> song(i + 1L, uri) },
                    height = 300.dp,
                    collapseFraction = { 0f },
                    isAtRest = { true },
                    sharedTransitionScope = null,
                    animatedVisibilityScope = null,
                )
            }
        }
    }

    private fun waitForPixels(vararg expected: Pair<Point, Color>) =
        composeTestRule.waitUntil(timeoutMillis = 10_000) { pixelsMatch(expected) }

    private fun pixelsMatch(expected: Array<out Pair<Point, Color>>): Boolean {
        val pixels = composeTestRule.onNodeWithTag(TAG).captureToImage().toPixelMap()
        return expected.all { (point, color) ->
            val x = (pixels.width * point.x).toInt()
            val y = (pixels.height * point.y).toInt()
            pixels[x, y].isCloseTo(color)
        }
    }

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

    private fun song(
        id: Long,
        albumArtUri: String,
    ) = Song(
        id = id,
        title = "Song $id",
        artist = "Queen",
        albumArtist = "Queen",
        album = "Greatest Hits",
        albumId = id,
        duration = 200_000,
        trackNumber = id.toInt(),
        year = 2024,
        dateAdded = 1000L,
        contentUri = null,
        albumArtUri = albumArtUri,
    )

    private data class Point(
        val x: Float,
        val y: Float,
    )

    private companion object {
        const val TAG = "ground"
        const val BROKEN_1 = "content://missing/1"
        const val BROKEN_2 = "content://missing/2"
        const val BROKEN_3 = "content://missing/3"
        val BEHIND = Color.Green

        // One point per four-cell tile (A, B, C, D), all but B below the name's band.
        val LEFT = Point(0.3f, 0.5f)
        val RIGHT_TOP = Point(0.8f, 0.2f)
        val RIGHT_BOTTOM = Point(0.8f, 0.5f)
        val BOTTOM = Point(0.5f, 0.8f)
    }
}
