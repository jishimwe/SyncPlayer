package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.albumdetail.AlbumTrackRow
import com.jpishimwe.syncplayer.ui.artistdetail.ArtistCatalogRow
import com.jpishimwe.syncplayer.ui.player.rememberNowPlayingSkin
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * List rows at a large font scale (#183): the row and its figure column grow with their text, and
 * at the default scale the 60 / 44 / 14 geometry is exactly what it was.
 *
 * Clipping is read from the text layout, not from `assertIsDisplayed`, which passes on a line that
 * is cut in half. A line that ends in an ellipsis because the screen is narrow is not clipped.
 */
class ListRowFontScaleTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var selectMode by mutableStateOf(false)

    private val song =
        Song(
            id = 1L,
            title = "Lyla",
            artist = "Oasis",
            albumArtist = "Various",
            album = "Hits",
            albumId = 1L,
            duration = 1_246_000L,
            trackNumber = 11,
            year = 2005,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )

    private val menu = SongMenu(onPlayNext = {})

    // ── the largest font scale: nothing is cut ──────────────────────────────────

    @Test
    fun songItem_atLargestScale_isNotClipped() {
        setContent(fontScale = 2f) { SongRow() }
        assertRowFits("Lyla", "Oasis", "20:46", subtitleIsSubstring = true)
    }

    @Test
    fun albumTrackRow_atLargestScale_isNotClipped() {
        setContent(fontScale = 2f) { AlbumRow() }
        assertRowFits("Lyla", "Oasis", "20:46")
        assertNotClipped(text("11"))
    }

    @Test
    fun artistCatalogRow_atLargestScale_isNotClipped() {
        setContent(fontScale = 2f) { ArtistRow() }
        assertRowFits("Lyla", "Hits", "20:46")
    }

    @Test
    fun playlistItem_atLargestScale_isNotClipped() {
        setContent(fontScale = 2f) { PlaylistRow() }
        assertRowFits("Mix", "49:00", subtitleIsSubstring = true)
    }

    @Test
    fun playingPlaylistItem_atLargestScale_keepsItsStateInWords() {
        setContent(fontScale = 2f) { PlaylistRow(PlaylistPlaybackState.Playing) }
        assertRowFits("Mix", "now\u00A0playing", subtitleIsSubstring = true)
    }

    // One line of text still fits 46dp at 2.0, so only a larger scale shows this row can grow.
    @Test
    fun historyRow_growsWhenItsTextNeedsMore() {
        setContent(fontScale = 3f) { HistorySection() }
        assertNotClipped(text("Lyla"))
        assertNotClipped(text("20:46"))
        val height = historyRow().getUnclippedBoundsInRoot().height.value
        assertTrue("history row should pass 46dp, was $height", height > 47f)
    }

    // ── the default font scale: nothing moves, select mode included ─────────────

    @Test
    fun songItem_atDefaultScale_keepsItsGeometry() {
        setContent(fontScale = 1f) { SongRow() }

        val row = row().getUnclippedBoundsInRoot()
        assertEquals("title inset", 16f + 44f + 14f, (text("Lyla").left() - row.left.value), 0.6f)
        val figure = text("20:46").getUnclippedBoundsInRoot()
        assertEquals("figure column", 44f, figure.width.value, 0.6f)
        assertHeightHoldsInSelectMode(60f) { row() }
    }

    @Test
    fun albumTrackRow_atDefaultScale_keepsItsGeometry() {
        setContent(fontScale = 1f) { AlbumRow() }

        val row = row().getUnclippedBoundsInRoot()
        assertEquals("title inset", 16f + 44f + 14f, (text("Lyla").left() - row.left.value), 0.6f)
        assertHeightHoldsInSelectMode(60f) { row() }
    }

    @Test
    fun artistCatalogRow_atDefaultScale_is60dp() {
        setContent(fontScale = 1f) { ArtistRow() }
        assertHeightHoldsInSelectMode(60f) { row() }
    }

    @Test
    fun playlistItem_atDefaultScale_is60dp() {
        setContent(fontScale = 1f) { PlaylistRow() }
        assertEquals(60f, row().getUnclippedBoundsInRoot().height.value, HEIGHT_TOLERANCE)
    }

    // The 48dp checkbox is taller than this row: it must not push it to 48dp.
    @Test
    fun historyRow_atDefaultScale_is46dp_inSelectModeToo() {
        setContent(fontScale = 1f) { HistorySection() }
        assertHeightHoldsInSelectMode(46f) { historyRow() }
    }

    // ── content ─────────────────────────────────────────────────────────────────

    private fun setContent(
        fontScale: Float,
        content: @Composable () -> Unit,
    ) {
        composeTestRule.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides density) {
                SyncPlayerTheme(darkTheme = true) {
                    Box(Modifier.width(SCREEN_WIDTH)) { content() }
                }
            }
        }
    }

    @Composable
    private fun SongRow() {
        SongItem(
            song = song,
            onClick = {},
            modifier = Modifier.testTag(ROW),
            menu = menu,
            selectMode = selectMode,
            checked = selectMode,
        )
    }

    @Composable
    private fun AlbumRow() {
        AlbumTrackRow(
            song = song,
            isPlaying = false,
            onClick = {},
            modifier = Modifier.testTag(ROW),
            selectMode = selectMode,
            checked = selectMode,
            trailing = { SongMenuOverflow(song = song, menu = menu) },
        )
    }

    @Composable
    private fun ArtistRow() {
        ArtistCatalogRow(
            imageUri = null,
            imageContentDescription = "",
            title = song.title,
            subtitle = song.album,
            figure = RowFigure.Duration(song.duration),
            isPlaying = false,
            onClick = {},
            modifier = Modifier.testTag(ROW),
            selectMode = selectMode,
            checked = selectMode,
            trailing = { SongMenuOverflow(song = song, menu = menu) },
        )
    }

    @Composable
    private fun PlaylistRow(playbackState: PlaylistPlaybackState = PlaylistPlaybackState.Default) {
        PlaylistItem(
            playlist =
                Playlist(
                    id = 1L,
                    name = "Mix",
                    createdAt = 0L,
                    songCount = 2,
                    totalDuration = 2_940_000L,
                ),
            playbackState = playbackState,
            onClick = {},
            onPlayClick = {},
            onRename = {},
            onDelete = {},
            modifier = Modifier.testTag(ROW),
        )
    }

    @Composable
    private fun HistorySection() {
        QueueHistorySection(
            history = listOf(QueueItem(song = song, index = 0, id = "q1")),
            expanded = true,
            skin = rememberNowPlayingSkin(swatch = null),
            onToggle = {},
            onSongClick = {},
            selection = SelectionState(if (selectMode) listOf("q1") else emptyList()),
        )
    }

    // ── measuring ───────────────────────────────────────────────────────────────

    private fun row() = composeTestRule.onNodeWithTag(ROW)

    // The history row takes no modifier, so it is found as the tappable node that merges the title.
    private fun historyRow() = composeTestRule.onNode(hasText("Lyla") and hasClickAction())

    private fun text(
        value: String,
        substring: Boolean = false,
    ) = composeTestRule.onNodeWithText(value, substring = substring, useUnmergedTree = true)

    private fun SemanticsNodeInteraction.left() = getUnclippedBoundsInRoot().left.value

    private fun assertRowFits(
        title: String,
        subtitle: String,
        figure: String? = null,
        subtitleIsSubstring: Boolean = false,
    ) {
        val row = row().getUnclippedBoundsInRoot()
        val lines =
            listOfNotNull(text(title), text(subtitle, subtitleIsSubstring), figure?.let(::text))
        lines.forEach { line ->
            assertNotClipped(line)
            val bounds = line.getUnclippedBoundsInRoot()
            assertTrue("$bounds is not inside the row $row", bounds.top >= row.top)
            assertTrue("$bounds is not inside the row $row", bounds.bottom <= row.bottom)
        }
    }

    /**
     * True for a line squeezed below its own height, and for one that wrapped or lost characters
     * because its column was too narrow ("20:46" drawn as "20:"). Not `didOverflowHeight`, which
     * also reports an ellipsis, nor `hasVisualOverflow`, whose width half also reports text that
     * merely has spare room beside it.
     */
    private fun assertNotClipped(node: SemanticsNodeInteraction) {
        val results = mutableListOf<TextLayoutResult>()
        node
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(results)
        val layout = results.single()
        val squeezed = layout.size.height < layout.multiParagraph.height
        val ellipsized = layout.isLineEllipsized(layout.lineCount - 1)
        val lostText = layout.multiParagraph.didExceedMaxLines && !ellipsized
        assertFalse("\"${layout.layoutInput.text}\" is clipped", squeezed || lostText)
    }

    private fun assertHeightHoldsInSelectMode(
        expected: Float,
        node: () -> SemanticsNodeInteraction,
    ) {
        assertEquals(expected, node().getUnclippedBoundsInRoot().height.value, HEIGHT_TOLERANCE)
        composeTestRule.runOnIdle { selectMode = true }
        composeTestRule.waitForIdle()
        assertEquals(
            "in select mode",
            expected,
            node().getUnclippedBoundsInRoot().height.value,
            HEIGHT_TOLERANCE,
        )
    }

    private companion object {
        const val ROW = "row"

        /** A narrow phone, and CI's emulator: a wide screen hides what a narrow one does to rows. */
        val SCREEN_WIDTH = 320.dp

        /** Half a dp absorbs pixel rounding and still tells 46dp from 48dp. */
        const val HEIGHT_TOLERANCE = 0.5f
    }
}
