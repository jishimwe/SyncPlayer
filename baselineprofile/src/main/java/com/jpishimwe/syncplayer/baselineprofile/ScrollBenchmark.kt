package com.jpishimwe.syncplayer.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The issue's "before" scenario as a repeatable macrobenchmark: cold launch, then the first
 * scroll over the Songs list. [FrameTimingMetric] reports frameDurationCpuMs P50/P90/P95/P99 —
 * the same tail the #84 `dumpsys gfxinfo` table tracks.
 *
 * - [coldScrollNoCompilation] is the "before": no AOT, everything JIT'd on first use.
 * - [coldScrollBaselineProfile] is the "after": the shipped profile AOT-compiled at install.
 *
 * Run with `:baselineprofile:connectedBenchmarkReleaseAndroidTest`.
 *
 * KNOWN LIMITATION (2026-09, AGP 9.0.1): the plugin-generated `benchmarkRelease` app variant
 * crashes on launch — R8's startup-profile DEX optimization miscompiles a Media3
 * `MediaCodecRenderer` method (`VerifyError`). `dexLayoutOptimization = false` fixes the shipped
 * `release` build but not this variant, so these tests cannot execute until the R8 bug is fixed
 * (or on a toolchain where it does not reproduce). The A1 before/after was taken with
 * `dumpsys gfxinfo` on the real `release` build instead — see the roadmap.
 */
@RunWith(AndroidJUnit4::class)
class ScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun coldScrollNoCompilation() = measureColdScroll(CompilationMode.None())

    @Test
    fun coldScrollBaselineProfile() =
        measureColdScroll(
            CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
        )

    private fun measureColdScroll(compilationMode: CompilationMode) =
        rule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            iterations = 10,
            setupBlock = {
                device.executeShellCommand(
                    "pm grant $PACKAGE_NAME android.permission.READ_MEDIA_AUDIO",
                )
                pressHome()
            },
        ) {
            startActivityAndWait()
            val list =
                device.wait(Until.findObject(By.scrollable(true)), 10_000L)
                    ?: return@measureRepeated
            list.setGestureMargin(device.displayWidth / 5)
            repeat(3) { list.fling(Direction.DOWN) }
            list.fling(Direction.UP)
            device.waitForIdle()
        }

    private companion object {
        const val PACKAGE_NAME = "com.jpishimwe.syncplayer"
    }
}
