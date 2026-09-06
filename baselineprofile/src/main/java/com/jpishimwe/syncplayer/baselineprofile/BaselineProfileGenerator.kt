package com.jpishimwe.syncplayer.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the app's baseline profile (PERF-A1 / #84).
 *
 * Two captures:
 * - [startup] — cold launch only, also written to the startup profile so dex layout is ordered
 *   for the first frame.
 * - [scrollAndNavigate] — the journey named in the issue: scroll Songs -> scroll Albums ->
 *   scroll Artists -> open Now Playing -> open the queue sheet. Baseline profile only.
 *
 * Selectors lean on visible text and content descriptions: the app does not enable
 * `testTagsAsResourceId`, so Compose test tags are not reachable from UiAutomator. The
 * post-scroll steps (Now Playing, queue) are best-effort — a missed element must not fail
 * profile capture, which is dominated by launch + list scrolling anyway.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() =
        rule.collect(
            packageName = PACKAGE_NAME,
            includeInStartupProfile = true,
        ) {
            grantMediaPermission()
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.scrollable(true)), CONTENT_TIMEOUT_MS)
        }

    @Test
    fun scrollAndNavigate() =
        rule.collect(
            packageName = PACKAGE_NAME,
            includeInStartupProfile = false,
        ) {
            grantMediaPermission()
            pressHome()
            startActivityAndWait()

            device.wait(Until.hasObject(By.scrollable(true)), CONTENT_TIMEOUT_MS)
            scrollCurrentList()

            openTab("Albums")
            scrollCurrentList()

            openTab("Artists")
            scrollCurrentList()

            openTab("Songs")
            device.waitForIdle()

            openNowPlayingAndQueue()
        }

    /**
     * Fresh install each iteration: re-grant the permission HomeScreen gates on. The MediaStore
     * scan then repopulates asynchronously, so callers must wait for content before scrolling.
     */
    private fun MacrobenchmarkScope.grantMediaPermission() {
        device.executeShellCommand("pm grant $PACKAGE_NAME android.permission.READ_MEDIA_AUDIO")
    }

    /** Flings the first scrollable container down and back up. No-op if nothing is scrollable yet. */
    private fun MacrobenchmarkScope.scrollCurrentList() {
        val list = device.wait(Until.findObject(By.scrollable(true)), CONTENT_TIMEOUT_MS) ?: return
        list.setGestureMargin(device.displayWidth / 5)
        repeat(2) { list.fling(Direction.DOWN) }
        list.fling(Direction.UP)
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.openTab(label: String) {
        val tab =
            device.wait(Until.findObject(By.text(label)), CONTENT_TIMEOUT_MS)
                ?: device.findObject(By.desc(label))
                ?: return
        tab.click()
        device.wait(Until.hasObject(By.scrollable(true)), CONTENT_TIMEOUT_MS)
        device.waitForIdle()
    }

    /**
     * Starts playback from the first song row, expands the mini player into Now Playing, then
     * opens the queue sheet. Each step is guarded — this is coverage, not a correctness assertion.
     */
    private fun MacrobenchmarkScope.openNowPlayingAndQueue() {
        runCatching {
            // Play the first visible song. Row has no id/desc, so tap by position in the list.
            device.click(device.displayWidth / 2, (device.displayHeight * 0.30).toInt())
            device.waitForIdle()

            // Expand the mini player (bottom bar, above the nav inset) into Now Playing.
            device.click(device.displayWidth / 2, (device.displayHeight * 0.90).toInt())

            val queueButton =
                device.wait(Until.findObject(By.desc("Queue")), CONTENT_TIMEOUT_MS)
                    ?: return@runCatching
            queueButton.click()
            device.wait(Until.hasObject(By.textContains("QUEUE")), SHEET_TIMEOUT_MS)
            device.waitForIdle()

            device.pressBack() // close the queue sheet
            device.pressBack() // collapse Now Playing
            device.waitForIdle()
        }
    }

    private companion object {
        const val PACKAGE_NAME = "com.jpishimwe.syncplayer"
        const val CONTENT_TIMEOUT_MS = 10_000L
        const val SHEET_TIMEOUT_MS = 3_000L
    }
}
