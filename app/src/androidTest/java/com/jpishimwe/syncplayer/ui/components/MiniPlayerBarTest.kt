package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule

/**
 * Direction DF1's geometry, measured.
 *
 * The bar carries almost no text, so the interesting assertions are dimensional: the 50/3/27 band
 * split and its 77/3 degraded form, the seam's filled fraction, and the cover spanning the whole
 * 80dp. Those are exactly the claims a code review cannot check and a screenshot can only
 * eyeball.
 */
class MiniPlayerBarTest {
    companion object {
        /**
         * #122: root cause of the intermittent "No compose hierarchies found in the app" failures.
         *
         * `createAndroidComposeRule<ComponentActivity>()` launches and tears down a fresh Activity
         * for every `@Test` (verified against the `ui-test-junit4`/`ui-test` 1.12.0 sources:
         * `AndroidComposeTestRule.apply()` wraps `ActivityScenarioRule` inside
         * `AndroidComposeUiTestEnvironment.runTest`, so each method gets its own launch/finish
         * pair). This class has 33 cases -- by a wide margin the most of any class in the
         * instrumented suite (the next-largest, `NowPlayingScreenContentTest`, has 22) -- so it
         * pays that launch/finish cost far more often than any other class.
         *
         * `getAllSemanticsNodes` (androidx.compose.ui.test `TestOwner.kt`) already waits up to two
         * seconds for a compose root to register before it throws that exact exception, and
         * `AndroidComposeTestRule.setContent()` calls `waitForIdle()` (which enforces that same
         * wait) right after posting content -- so this is not a framework bug and not a case of
         * this file's `setContent()` helper missing a wait. It is a real, if rare, Activity launch
         * taking longer than that 2-second grace window on-device. Confirmed contributor: this
         * device runs with `window_animation_scale` / `transition_animation_scale` /
         * `animator_duration_scale` all at the default `1` (checked via `adb shell settings get
         * global ...` before this fix), so every one of this class's 33 Activity transitions carries
         * real, system-driven animation time instead of completing immediately -- exactly the kind
         * of variance that occasionally pushes a launch past two seconds, and precisely why AndroidX's
         * own testing guidance calls out disabling these scales for instrumented UI runs.
         *
         * The fix is to remove that variance for the class, not to wait longer or retry: zero the
         * three scales before the class's tests run and restore whatever was there afterward. This
         * runs once for the whole class (a `@ClassRule`, not a per-test rule) since the risk this
         * addresses is systemic to the class's Activity churn, not to any single test.
         *
         * `@JvmField`, not `@JvmStatic`: with `@JvmStatic` the annotation lands on a private static
         * field and JUnit rejects the whole class ("The @ClassRule ... must be public").
         */
        @JvmField
        @ClassRule
        val disableSystemAnimationsRule: TestRule = DisableSystemAnimationsRule()
    }

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * The bar fills the root and every width assertion is made against the root's own bounds.
     *
     * An earlier draft pinned it to 390dp, which passed only because the device happened to be
     * forced to a 411dp viewport for screenshots; at this phone's native 600dpi it is 384dp wide
     * and every absolute-width assertion would have failed. Widths here are relational on purpose.
     */
    private fun rootWidth() = composeTestRule.onRoot().getUnclippedBoundsInRoot().right

    private fun song(
        id: Long,
        title: String,
    ) = Song(
        id = id,
        title = title,
        artist = "Bob Sinclar",
        albumArtist = "Bob Sinclar",
        album = "Western Dream",
        albumId = 1L,
        duration = 213_000L,
        trackNumber = 1,
        year = 2006,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
    )

    private val current = song(1L, "strange clouds")

    private fun queueOf(size: Int): List<QueueItem> =
        listOf(QueueItem(current, 0, id = "0")) +
            List(size - 1) {
                QueueItem(song(10L + it, "Party at a Rich Dude's House"), it + 1, id = "${it + 1}")
            }

    private fun setContent(
        uiState: PlayerUiState,
        onEvent: (PlayerEvent) -> Unit = {},
        onClick: () -> Unit = {},
        onOpenQueue: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                MiniPlayer(
                    uiState = uiState,
                    onEvent = onEvent,
                    onClick = onClick,
                    onOpenQueue = onOpenQueue,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    private fun queuedState(
        positionMs: Long = 136_000L,
        playbackState: PlaybackState = PlaybackState.PLAYING,
        queueSize: Int = 12,
    ) = PlayerUiState(
        currentSong = current,
        playbackState = playbackState,
        currentPosition = positionMs,
        duration = 213_000L,
        queue = queueOf(queueSize),
        currentQueueIndex = 0,
        // Load-bearing since #108. The bar reads the NEXT band's title from nextQueueIndex, NOT
        // from currentQueueIndex + 1, so that shuffle cannot make it name the wrong track. That
        // field defaults to -1, and a "queued" fixture which leaves it there renders the
        // *degraded* bar -- no NEXT band in the tree at all and a 77dp solo NOW band -- which is
        // exactly what every assertion below is not about. Index 1 is the next slot in play order
        // for this unshuffled queue, which is what PlayerRepositoryImpl.neighbourIndices reports.
        nextQueueIndex = 1,
        // Likewise the count: it is carried in play order now rather than derived from the queue's
        // size, so a fixture has to state it. 11 is this unshuffled queue's remainder after index 0.
        upNextCount = queueSize - 1,
    )

    private fun dayOneState() =
        PlayerUiState(
            currentSong = song(1L, "Wild Ones"),
            playbackState = PlaybackState.PAUSED,
            currentPosition = 0L,
            duration = 232_000L,
            queue = listOf(QueueItem(song(1L, "Wild Ones"), 0, id = "0")),
            currentQueueIndex = 0,
        )

    // ── the band split ──────────────────────────────────────────────────────────

    @Test
    fun queued_nowBandIs48dp() {
        // DRIFT-4: exactly the Material touch-target minimum, so the transport controls' 48dp hit
        // targets seat in it without clipping.
        setContent(queuedState())
        composeTestRule
            .onNodeWithTag(MINI_PLAYER_NOW_BAND_TEST_TAG)
            .assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun queued_nextBandIs29dp() {
        setContent(queuedState())
        composeTestRule
            .onNodeWithTag(MINI_PLAYER_NEXT_BAND_TEST_TAG)
            .assertHeightIsEqualTo(29.dp)
    }

    @Test
    fun seamIs3dp() {
        setContent(queuedState())
        composeTestRule.onNodeWithTag(MINI_PLAYER_SEAM_TEST_TAG).assertHeightIsEqualTo(3.dp)
    }

    @Test
    fun queued_bandsSumToTheBarHeight() {
        setContent(queuedState())
        val now = composeTestRule.onNodeWithTag(MINI_PLAYER_NOW_BAND_TEST_TAG)
        val next = composeTestRule.onNodeWithTag(MINI_PLAYER_NEXT_BAND_TEST_TAG)
        val top = now.getUnclippedBoundsInRoot().top
        val bottom = next.getUnclippedBoundsInRoot().bottom
        assertEquals(MiniPlayerHeight.value, (bottom - top).value, 0.5f)
    }

    @Test
    fun seamSitsBetweenTheTwoBands() {
        setContent(queuedState())
        val nowBottom =
            composeTestRule
                .onNodeWithTag(MINI_PLAYER_NOW_BAND_TEST_TAG)
                .getUnclippedBoundsInRoot()
                .bottom
        val seam =
            composeTestRule.onNodeWithTag(MINI_PLAYER_SEAM_TEST_TAG).getUnclippedBoundsInRoot()
        val nextTop =
            composeTestRule
                .onNodeWithTag(MINI_PLAYER_NEXT_BAND_TEST_TAG)
                .getUnclippedBoundsInRoot()
                .top
        assertEquals(nowBottom.value, seam.top.value, 0.5f)
        assertEquals(nextTop.value, seam.bottom.value, 0.5f)
    }

    // ── the degraded state: no NEXT band at all ─────────────────────────────────

    @Test
    fun nothingQueued_omitsTheNextBand() {
        setContent(dayOneState())
        composeTestRule.onNodeWithTag(MINI_PLAYER_NEXT_BAND_TEST_TAG).assertDoesNotExist()
    }

    @Test
    fun nothingQueued_nowBandTakesTheNextBandsHeight() {
        setContent(dayOneState())
        composeTestRule
            .onNodeWithTag(MINI_PLAYER_NOW_BAND_TEST_TAG)
            .assertHeightIsEqualTo(77.dp)
    }

    @Test
    fun nothingQueued_seamDropsToTheBarsBottomEdge() {
        setContent(dayOneState())
        val cover =
            composeTestRule.onNodeWithTag(MINI_PLAYER_COVER_TEST_TAG).getUnclippedBoundsInRoot()
        val seam =
            composeTestRule.onNodeWithTag(MINI_PLAYER_SEAM_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(cover.bottom.value, seam.bottom.value, 0.5f)
    }

    @Test
    fun nothingQueued_hasNoQueueCount() {
        setContent(dayOneState())
        composeTestRule.onNodeWithText("NEXT").assertDoesNotExist()
    }

    // ── the seam is the playhead ────────────────────────────────────────────────

    @Test
    fun seamFillIsTheProgressFractionOfTheTrack() {
        // 136s of 213s == 0.6385.
        setContent(queuedState(positionMs = 136_000L))
        val track =
            composeTestRule.onNodeWithTag(MINI_PLAYER_SEAM_TEST_TAG).getUnclippedBoundsInRoot()
        val fill =
            composeTestRule.onNodeWithTag(MINI_PLAYER_SEAM_FILL_TEST_TAG).getUnclippedBoundsInRoot()
        val measured = (fill.right - fill.left).value / (track.right - track.left).value
        assertEquals(136_000f / 213_000f, measured, 0.02f)
    }

    @Test
    fun seamSpansFromTheCoverToTheBarsRightEdge() {
        setContent(queuedState())
        val cover =
            composeTestRule.onNodeWithTag(MINI_PLAYER_COVER_TEST_TAG).getUnclippedBoundsInRoot()
        val seam =
            composeTestRule.onNodeWithTag(MINI_PLAYER_SEAM_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(cover.right.value, seam.left.value, 0.5f)
        assertEquals(rootWidth().value, seam.right.value, 0.5f)
    }

    @Test
    fun atZero_theSeamHasNoFill() {
        setContent(dayOneState())
        val fill =
            composeTestRule.onNodeWithTag(MINI_PLAYER_SEAM_FILL_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(0f, (fill.right - fill.left).value, 0.5f)
    }

    // ── the cover ───────────────────────────────────────────────────────────────

    @Test
    fun coverIsAFullBleed80dpSquareAtTheLeftEdge() {
        setContent(queuedState())
        val cover = composeTestRule.onNodeWithTag(MINI_PLAYER_COVER_TEST_TAG)
        cover.assertHeightIsEqualTo(MiniPlayerHeight)
        cover.assertWidthIsEqualTo(MiniPlayerHeight)
        assertEquals(0f, cover.getUnclippedBoundsInRoot().left.value, 0.5f)
    }

    @Test
    fun missingArtRendersTheFallbackDiscRatherThanAGap() {
        setContent(queuedState())
        // Unmerged: the cover is clickable, so it is a semantics merge boundary and the disc
        // inside it does not surface as its own node in the merged tree.
        composeTestRule
            .onNodeWithTag(MINI_PLAYER_COVER_FALLBACK_TEST_TAG, useUnmergedTree = true)
            .assertIsDisplayed()
    }

    // ── the NEXT band's content and its one action ──────────────────────────────

    @Test
    fun queued_namesTheNextTrack() {
        setContent(queuedState())
        composeTestRule.onNodeWithText("Party at a Rich Dude's House").assertIsDisplayed()
    }

    @Test
    fun queued_countsWhatIsLeftAfterTheCurrentTrack() {
        // 12 in the queue at index 0 leaves 11.
        setContent(queuedState(queueSize = 12))
        composeTestRule.onNodeWithText("11 QUEUED").assertIsDisplayed()
    }

    @Test
    fun tappingTheNextBandOpensTheQueue() {
        var opened = false
        setContent(queuedState(), onOpenQueue = { opened = true })
        composeTestRule.onNodeWithTag(MINI_PLAYER_NEXT_BAND_TEST_TAG).performClick()
        assertTrue(opened)
    }

    @Test
    fun tappingTheNextBandDoesNotOpenNowPlaying() {
        var expanded = false
        setContent(queuedState(), onClick = { expanded = true })
        composeTestRule.onNodeWithTag(MINI_PLAYER_NEXT_BAND_TEST_TAG).performClick()
        assertTrue(!expanded)
    }

    @Test
    fun tappingTheNowBandOpensNowPlaying() {
        var expanded = false
        setContent(queuedState(), onClick = { expanded = true })
        composeTestRule.onNodeWithTag(MINI_PLAYER_NOW_BAND_TEST_TAG).performClick()
        assertTrue(expanded)
    }

    // ── transport ───────────────────────────────────────────────────────────────

    @Test
    fun playing_showsThePauseGlyph() {
        setContent(queuedState(playbackState = PlaybackState.PLAYING))
        composeTestRule.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    @Test
    fun paused_showsThePlayGlyph() {
        setContent(queuedState(playbackState = PlaybackState.PAUSED))
        composeTestRule.onNodeWithContentDescription("Play").assertIsDisplayed()
    }

    @Test
    fun thereIsNoSkipPreviousInTheBar() {
        setContent(queuedState())
        composeTestRule.onNodeWithContentDescription("Skip previous").assertDoesNotExist()
    }

    @Test
    fun skipNextEmitsItsEvent() {
        var event: PlayerEvent? = null
        setContent(queuedState(), onEvent = { event = it })
        composeTestRule.onNodeWithContentDescription("Skip next").performClick()
        assertEquals(PlayerEvent.SkipToNext, event)
    }

    @Test
    fun playPauseEmitsItsEvent() {
        var event: PlayerEvent? = null
        setContent(queuedState(), onEvent = { event = it })
        composeTestRule.onNodeWithContentDescription("Pause").performClick()
        assertEquals(PlayerEvent.PlayPause, event)
    }

    // DRIFT-4: the drawn glyph is 40dp but the tappable area must clear 48dp. These measure the
    // clickable node (the merge boundary contentDescription resolves to), not the icon.

    @Test
    fun playPauseHasA48dpTouchTarget() {
        setContent(queuedState(playbackState = PlaybackState.PLAYING))
        composeTestRule
            .onNodeWithContentDescription("Pause")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun skipNextHasA48dpTouchTarget() {
        setContent(queuedState())
        composeTestRule
            .onNodeWithContentDescription("Skip next")
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun remainingTimeCountsDownFromTheDuration() {
        // 213s - 136s == 77s == -1:17.
        setContent(queuedState(positionMs = 136_000L))
        composeTestRule.onNodeWithText("-1:17").assertIsDisplayed()
    }

    // ── the NEXT band's tap target reaches through the nav inset ─────────────────

    private fun setContentWithInset(
        uiState: PlayerUiState,
        onOpenQueue: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                MiniPlayer(
                    uiState = uiState,
                    onEvent = {},
                    onClick = {},
                    onOpenQueue = onOpenQueue,
                    navigationBarInset = 24.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Test
    fun queued_navInsetOpensTheQueueLikeTheNextBand() {
        var opened = false
        setContentWithInset(queuedState(), onOpenQueue = { opened = true })
        composeTestRule.onNodeWithTag(MINI_PLAYER_NAV_INSET_TEST_TAG).assertHasClickAction()
        composeTestRule.onNodeWithTag(MINI_PLAYER_NAV_INSET_TEST_TAG).performClick()
        assertTrue(opened)
    }

    @Test
    fun queued_navInsetTapTargetIsContiguousWithTheNextBand() {
        setContentWithInset(queuedState())
        val next =
            composeTestRule.onNodeWithTag(MINI_PLAYER_NEXT_BAND_TEST_TAG).getUnclippedBoundsInRoot()
        val inset =
            composeTestRule.onNodeWithTag(MINI_PLAYER_NAV_INSET_TEST_TAG).getUnclippedBoundsInRoot()
        assertEquals(next.bottom.value, inset.top.value, 0.5f)
        // 29dp band + 24dp inset == a ~53dp reachable strip, over the 48dp Material minimum.
        val reach = (next.bottom - next.top).value + (inset.bottom - inset.top).value
        assertTrue("reachable NEXT strip $reach dp < 48dp", reach >= 48f)
    }

    @Test
    fun dayOne_navInsetIsNotClickable() {
        // Nothing queued -> no NEXT band -> the inset is plain ground, not a second queue target.
        setContentWithInset(dayOneState())
        composeTestRule.onNodeWithTag(MINI_PLAYER_NAV_INSET_TEST_TAG).assertHasNoClickAction()
    }

    // ── the swatch seam stays legible in greyscale ──────────────────────────────

    private val seamTrackOverContainer = Color(0xFF201F1F)
    private val onSurface = Color(0xFFE5E2E1)

    @Test
    fun contrastRatioIsSymmetricAndAtLeastOne() {
        assertEquals(
            contrastRatio(seamTrackOverContainer, onSurface),
            contrastRatio(onSurface, seamTrackOverContainer),
            0.0001f,
        )
        assertTrue(contrastRatio(seamTrackOverContainer, seamTrackOverContainer) >= 1f - 0.0001f)
    }

    @Test
    fun seamFillLeavesAHighContrastSwatchAlone() {
        // The Kid Cudi orange measured 4.01:1 against the track in the spike -- already clears.
        val orange = Color(0xFFF08058)
        assertEquals(orange, seamFillForContrast(orange, seamTrackOverContainer, onSurface))
    }

    @Test
    fun seamFillLiftsALowContrastSwatchUntilItClearsTheThreshold() {
        // The EVERGLOW purple measured 1.11:1 -- reads by hue only, vanishes in greyscale.
        val purple = Color(0xFF603078)
        val lifted = seamFillForContrast(purple, seamTrackOverContainer, onSurface)
        assertNotEquals(purple, lifted)
        assertTrue(contrastRatio(lifted, seamTrackOverContainer) >= SEAM_MIN_CONTRAST - 0.05f)
    }
}
